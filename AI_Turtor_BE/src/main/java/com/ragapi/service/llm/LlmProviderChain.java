package com.ragapi.service.llm;
import com.ragapi.service.chat.ChatGenerationGate;

import com.ragapi.harness.util.PromptTokenBudget;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

@Slf4j
final class LlmProviderChain {

    @FunctionalInterface
    interface Generator {
        String generate(String prompt) throws Exception;
    }

    /** A provider call with its own completion budget; never streamed. */
    @FunctionalInterface
    interface SizedGenerator {
        String generate(String prompt, int maxTokens) throws Exception;
    }

    record Provider(String name, String model, Generator generator, SizedGenerator sized) {
        Provider(String name, String model, Generator generator) {
            this(name, model, generator, null);
        }

        /** With {@code maxTokens > 0} and a sized generator, asks for that many completion tokens. */
        String generate(String prompt, int maxTokens) throws Exception {
            return sized != null && maxTokens > 0 ? sized.generate(prompt, maxTokens) : generator.generate(prompt);
        }
    }

    /** {@code prompt}: the prompt the answering provider was actually sent, after any shortening. */
    record Result(String text, String provider, String model, String prompt) {}

    private final List<Provider> providers;
    private final Duration cooldown;
    private final Duration quotaSoftCooldown;
    private final Duration quotaCooldown;
    private final Duration dailyQuotaCooldown;
    private final Duration generationDeadline;
    private final boolean reorderOnQuota;
    private final Clock clock;
    private final Map<String, Instant> unavailableUntil = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> quotaStrikes = new ConcurrentHashMap<>();
    private final Map<String, ProviderMetrics> metrics = new ConcurrentHashMap<>();
    private volatile Runnable cancelCheck = () -> {};

    void setCancelCheck(Runnable cancelCheck) {
        this.cancelCheck = cancelCheck == null ? () -> {} : cancelCheck;
    }

    LlmProviderChain(List<Provider> providers, Duration cooldown) {
        this(providers, cooldown, Duration.ofMinutes(2), Duration.ofMinutes(15), Duration.ofHours(24), true, Clock.systemUTC());
    }

    LlmProviderChain(List<Provider> providers, Duration cooldown, Clock clock) {
        this(providers, cooldown, Duration.ofMinutes(2), Duration.ofMinutes(15), Duration.ofHours(24), true, clock);
    }

    LlmProviderChain(List<Provider> providers, Duration cooldown, Duration quotaCooldown,
                     Duration dailyQuotaCooldown, Clock clock) {
        this(providers, cooldown, Duration.ofMinutes(2), quotaCooldown, dailyQuotaCooldown, true, clock);
    }

    LlmProviderChain(
            List<Provider> providers,
            Duration cooldown,
            Duration quotaSoftCooldown,
            Duration quotaCooldown,
            Duration dailyQuotaCooldown,
            boolean reorderOnQuota,
            Clock clock
    ) {
        this(providers, cooldown, quotaSoftCooldown, quotaCooldown, dailyQuotaCooldown,
                reorderOnQuota, Duration.ZERO, clock);
    }

    LlmProviderChain(
            List<Provider> providers,
            Duration cooldown,
            Duration quotaSoftCooldown,
            Duration quotaCooldown,
            Duration dailyQuotaCooldown,
            boolean reorderOnQuota,
            Duration generationDeadline,
            Clock clock
    ) {
        if (providers == null || providers.isEmpty()) {
            throw new IllegalArgumentException("At least one LLM provider must be configured");
        }
        this.providers = new ArrayList<>(providers);
        this.cooldown = cooldown == null || cooldown.isNegative() ? Duration.ZERO : cooldown;
        this.quotaSoftCooldown = quotaSoftCooldown == null || quotaSoftCooldown.isNegative() ? Duration.ZERO : quotaSoftCooldown;
        this.quotaCooldown = quotaCooldown == null || quotaCooldown.isNegative() ? Duration.ZERO : quotaCooldown;
        this.dailyQuotaCooldown = dailyQuotaCooldown == null || dailyQuotaCooldown.isNegative() ? Duration.ZERO : dailyQuotaCooldown;
        this.generationDeadline = generationDeadline == null || generationDeadline.isNegative()
                ? Duration.ZERO
                : generationDeadline;
        this.reorderOnQuota = reorderOnQuota;
        this.clock = clock;
        providers.forEach(provider -> {
            metrics.put(provider.name(), new ProviderMetrics(provider.model()));
            quotaStrikes.put(provider.name(), new AtomicLong());
        });
    }

    Result generate(String prompt) throws Exception {
        return generate(prompt, 0, ignored -> true);
    }

    /**
     * Runs a quality fallback on a different provider/model than the provider
     * that would currently be selected first. This is intentionally separate
     * from transport fallback: a provider may return HTTP 200 while producing
     * an unusable refusal.
     */
    Result generateQualityFallback(String prompt) throws Exception {
        return generateQualityFallback(prompt, ignored -> true);
    }

    Result generateQualityFallback(String prompt, Predicate<String> acceptableAnswer) throws Exception {
        return generateQualityFallback(prompt, acceptableAnswer, Set.of());
    }

    /** A quality fallback that never tries the excluded models (see {@link #withoutModels}). */
    Result generateQualityFallback(String prompt, Predicate<String> acceptableAnswer, Set<String> excludedModels)
            throws Exception {
        return generateFromOrder(prompt, withoutModels(orderedProviders(clock.instant()), excludedModels), 1,
                acceptableAnswer == null ? ignored -> true : acceptableAnswer);
    }

    /** The normal chain order without the excluded models. */
    Result generateExcluding(String prompt, Set<String> excludedModels) throws Exception {
        return generateFromOrder(prompt, withoutModels(orderedProviders(clock.instant()), excludedModels), 0,
                ignored -> true);
    }

    /**
     * Drops providers whose model is excluded (for example the {@code openrouter/free} router, which
     * picks a different model on each call). Course content and its grounding check use only
     * fixed models; when every provider is excluded the call fails instead of using one.
     */
    static List<Provider> withoutModels(List<Provider> order, Set<String> excludedModels) {
        if (excludedModels == null || excludedModels.isEmpty()) {
            return order;
        }
        List<Provider> allowed = order.stream()
                .filter(provider -> provider.model() == null
                        || !excludedModels.contains(provider.model().trim().toLowerCase(Locale.ROOT)))
                .toList();
        if (allowed.isEmpty()) {
            throw new IllegalStateException("No LLM provider with a fixed model is configured");
        }
        return allowed;
    }

    /**
     * Tries providers whose model matches the preferred model list first, in
     * the given order; the remaining providers keep their normal chain order
     * as a safety net. Used by Worker 1 (main answer generation).
     */
    Result generatePreferringModels(String prompt, List<String> preferredModels) throws Exception {
        return generatePreferringModels(prompt, preferredModels, Set.of());
    }

    Result generatePreferringModels(String prompt, List<String> preferredModels, Set<String> excludedModels)
            throws Exception {
        List<Provider> ordered = withoutModels(orderedProviders(clock.instant()), excludedModels);
        if (preferredModels == null || preferredModels.isEmpty()) {
            return generateFromOrder(prompt, ordered, 0, ignored -> true);
        }
        return generateFromOrder(prompt, preferredFirst(ordered, preferredModels), 0, ignored -> true);
    }

    /** Providers of the preferred models first, in that order, then the rest in their order. */
    static List<Provider> preferredFirst(List<Provider> ordered, List<String> preferredModels) {
        if (preferredModels == null || preferredModels.isEmpty()) {
            return ordered;
        }
        List<Provider> attemptOrder = new ArrayList<>();
        for (String preferred : preferredModels) {
            if (preferred == null || preferred.isBlank()) {
                continue;
            }
            String wanted = preferred.trim().toLowerCase(Locale.ROOT);
            ordered.stream()
                    .filter(provider -> provider.model() != null
                            && provider.model().trim().toLowerCase(Locale.ROOT).equals(wanted))
                    .filter(provider -> !attemptOrder.contains(provider))
                    .forEach(attemptOrder::add);
        }
        ordered.stream()
                .filter(provider -> !attemptOrder.contains(provider))
                .forEach(attemptOrder::add);
        return attemptOrder;
    }

    /**
     * The order a call tries providers in: cooling providers last, excluded models dropped,
     * preferred models first. The same order the String entry points use.
     */
    List<Provider> attemptOrder(List<String> preferredModels, Set<String> excludedModels) {
        return preferredFirst(withoutModels(orderedProviders(clock.instant()), excludedModels), preferredModels);
    }

    Duration generationDeadline() {
        return generationDeadline;
    }

    void checkCancelled() {
        cancelCheck.run();
    }

    /** A provider answered and the answer was used. */
    void recordSuccess(Provider provider, long elapsedMs) {
        ProviderMetrics providerMetrics = metricsOf(provider);
        providerMetrics.attempts.incrementAndGet();
        unavailableUntil.remove(provider.name());
        providerMetrics.successes.incrementAndGet();
        providerMetrics.lastSuccessAt = clock.instant();
        providerMetrics.recordLatency(elapsedMs);
        log.info("LLM provider attempt succeeded: provider={}, model={}, elapsedMs={}",
                provider.name(), provider.model(), elapsedMs);
    }

    /** A provider answered, but the answer failed the caller's quality gate. */
    void recordQualityRejection(Provider provider, long elapsedMs) {
        ProviderMetrics providerMetrics = metricsOf(provider);
        providerMetrics.attempts.incrementAndGet();
        providerMetrics.qualityRejections.incrementAndGet();
        providerMetrics.lastFailureAt = clock.instant();
        providerMetrics.lastFailureKind = "QUALITY_REJECTED";
        providerMetrics.recordLatency(elapsedMs);
        log.warn("LLM provider answer rejected by quality gate: provider={}, model={}, elapsedMs={}",
                provider.name(), provider.model(), elapsedMs);
    }

    /**
     * A provider attempt failed: the same metrics and cooldown as the String entry points, except
     * that a wait the provider named replaces the default quota cooldown.
     */
    FailureKind recordFailure(Provider provider, Throwable error, long elapsedMs, Duration providerWait) {
        ProviderMetrics providerMetrics = metricsOf(provider);
        providerMetrics.attempts.incrementAndGet();
        Instant completedAt = clock.instant();
        FailureKind failureKind = classifyFailure(error);
        providerMetrics.failures.incrementAndGet();
        providerMetrics.lastFailureAt = completedAt;
        providerMetrics.lastFailureKind = failureKind.name();
        providerMetrics.recordLatency(elapsedMs);
        log.warn("LLM provider attempt failed: provider={}, model={}, elapsedMs={}, kind={}, error={}",
                provider.name(), provider.model(), elapsedMs, failureKind, summarize(error));
        if (failureKind == FailureKind.FATAL_REQUEST) {
            return failureKind;
        }
        if (failureKind == FailureKind.QUOTA) {
            providerMetrics.quotaFailures.incrementAndGet();
            long strikes = quotaStrikes.computeIfAbsent(provider.name(), ignored -> new AtomicLong())
                    .incrementAndGet();
            if (reorderOnQuota) {
                moveProviderToEnd(provider);
            }
            Duration standard = cooldownFor(error, failureKind, strikes);
            applyCooldown(provider.name(), completedAt, providerWait != null && !providerWait.isNegative()
                    && providerWait.compareTo(standard) < 0 && !standard.equals(dailyQuotaCooldown)
                    ? providerWait : standard);
        } else if (failureKind == FailureKind.AUTH) {
            providerMetrics.authFailures.incrementAndGet();
            applyCooldown(provider.name(), completedAt, dailyQuotaCooldown);
            if (reorderOnQuota) {
                moveProviderToEnd(provider);
            }
        } else {
            applyCooldown(provider.name(), completedAt, cooldown);
        }
        return failureKind;
    }

    static FailureKind classify(Throwable error) {
        return classifyFailure(error);
    }

    static boolean isLocal(Provider provider) {
        return isLocalFallback(provider);
    }

    private ProviderMetrics metricsOf(Provider provider) {
        return metrics.computeIfAbsent(provider.name(), ignored -> new ProviderMetrics(provider.model()));
    }

    private Result generate(String prompt, int providersToSkip, Predicate<String> acceptableAnswer) throws Exception {
        return generateFromOrder(prompt, orderedProviders(clock.instant()), providersToSkip, acceptableAnswer);
    }

    private Result generateFromOrder(
            String prompt,
            List<Provider> attemptOrder,
            int providersToSkip,
            Predicate<String> acceptableAnswer
    ) throws Exception {
        Exception lastFailure = null;
        long generationStartedNanos = System.nanoTime();
        String activePrompt = prompt;
        boolean[] retriedOversized = new boolean[attemptOrder.size()];
        if (providersToSkip >= attemptOrder.size()) {
            throw new IllegalStateException("No alternate LLM provider is configured for quality fallback");
        }
        for (int index = Math.max(0, providersToSkip); index < attemptOrder.size(); index++) {
            Provider provider = attemptOrder.get(index);
            if (deadlineReached(generationStartedNanos) && !isLocalFallback(provider)) {
                lastFailure = new java.util.concurrent.TimeoutException(
                        "LLM generation deadline exceeded after " + generationDeadline.toSeconds() + " seconds");
                if (hasLocalFallbackAfter(attemptOrder, index)) {
                    continue;
                }
                break;
            }
            ProviderMetrics providerMetrics = metrics.get(provider.name());
            providerMetrics.attempts.incrementAndGet();
            long startedNanos = System.nanoTime();
            try {
                cancelCheck.run();
                String text = provider.generator().generate(activePrompt);
                cancelCheck.run();
                long elapsedMs = elapsedMillis(startedNanos);
                Instant completedAt = clock.instant();
                if (!acceptableAnswer.test(text)) {
                    providerMetrics.qualityRejections.incrementAndGet();
                    providerMetrics.lastFailureAt = completedAt;
                    providerMetrics.lastFailureKind = "QUALITY_REJECTED";
                    providerMetrics.recordLatency(elapsedMs);
                    lastFailure = new IllegalStateException(
                            "Provider returned an answer rejected by the quality gate: " + provider.name());
                    log.warn("LLM provider answer rejected by quality gate: provider={}, model={}, elapsedMs={}",
                            provider.name(), provider.model(), elapsedMs);
                    continue;
                }
                unavailableUntil.remove(provider.name());
                providerMetrics.successes.incrementAndGet();
                providerMetrics.lastSuccessAt = completedAt;
                providerMetrics.recordLatency(elapsedMs);
                log.info("LLM provider attempt succeeded: provider={}, model={}, elapsedMs={}",
                        provider.name(), provider.model(), elapsedMs);
                return new Result(text, provider.name(), provider.model(), activePrompt);
            } catch (ChatGenerationGate.GenerationCancelledException cancelled) {
                throw cancelled;
            } catch (Exception error) {
                String errorText = summarize(error);
                if (!retriedOversized[index] && PromptTokenBudget.inputExceedsReportedLimit(errorText)) {
                    String shorter = PromptTokenBudget.shrinkToReportedLimit(activePrompt, errorText);
                    if (shorter.length() < activePrompt.length()) {
                        log.warn(
                                "LLM prompt exceeded the provider token limit; retrying a shorter prompt: provider={}, chars {} -> {}",
                                provider.name(), activePrompt.length(), shorter.length());
                        activePrompt = shorter;
                        retriedOversized[index] = true;
                        index--;
                        continue;
                    }
                }
                long elapsedMs = elapsedMillis(startedNanos);
                Instant completedAt = clock.instant();
                FailureKind failureKind = classifyFailure(error);
                providerMetrics.failures.incrementAndGet();
                providerMetrics.lastFailureAt = completedAt;
                providerMetrics.lastFailureKind = failureKind.name();
                providerMetrics.recordLatency(elapsedMs);
                log.warn("LLM provider attempt failed: provider={}, model={}, elapsedMs={}, kind={}, error={}",
                        provider.name(), provider.model(), elapsedMs, failureKind, summarize(error));
                if (failureKind == FailureKind.FATAL_REQUEST) {
                    throw error;
                }
                if (failureKind == FailureKind.QUOTA) {
                    providerMetrics.quotaFailures.incrementAndGet();
                    long strikes = quotaStrikes.computeIfAbsent(provider.name(), ignored -> new AtomicLong())
                            .incrementAndGet();
                    if (reorderOnQuota) {
                        moveProviderToEnd(provider);
                    }
                    applyCooldown(provider.name(), completedAt, cooldownFor(error, failureKind, strikes));
                } else if (failureKind == FailureKind.AUTH) {
                    providerMetrics.authFailures.incrementAndGet();
                    applyCooldown(provider.name(), completedAt, dailyQuotaCooldown);
                    if (reorderOnQuota) {
                        moveProviderToEnd(provider);
                    }
                } else {
                    applyCooldown(provider.name(), completedAt, cooldown);
                }
                if (lastFailure != null) {
                    error.addSuppressed(lastFailure);
                }
                lastFailure = error;
            }
        }
        if (lastFailure != null) {
            throw lastFailure;
        }
        throw new IllegalStateException("All configured LLM providers are cooling down");
    }

    boolean isCoolingDown(String providerName) {
        Instant blockedUntil = unavailableUntil.get(providerName);
        return blockedUntil != null && clock.instant().isBefore(blockedUntil);
    }

    /** A failure worth one non-streaming retry on the same provider: not quota, key or bad request. */
    static boolean isStreamingFallbackCandidate(Throwable error) {
        return classifyFailure(error) == FailureKind.TRANSIENT
                && !normalizeFailureText(summarize(error)).contains("timeout");
    }

    static boolean isRetryableProviderFailure(Throwable error) {
        return classifyFailure(error) != FailureKind.FATAL_REQUEST;
    }

    private List<Provider> orderedProviders(Instant now) {
        List<Provider> ready = new ArrayList<>();
        List<Provider> cooling = new ArrayList<>();
        synchronized (providers) {
            for (Provider provider : providers) {
                Instant blockedUntil = unavailableUntil.get(provider.name());
                if (blockedUntil != null && now.isBefore(blockedUntil)) {
                    metrics.get(provider.name()).skipped.incrementAndGet();
                    cooling.add(provider);
                } else {
                    ready.add(provider);
                }
            }
        }
        ready.addAll(cooling);
        return ready;
    }

    private void moveProviderToEnd(Provider provider) {
        synchronized (providers) {
            providers.removeIf(existing -> existing.name().equals(provider.name()));
            providers.add(provider);
        }
    }

    private void applyCooldown(String providerName, Instant now, Duration selectedCooldown) {
        if (!selectedCooldown.isZero()) {
            unavailableUntil.put(providerName, now.plus(selectedCooldown));
        }
    }

    private Duration cooldownFor(Throwable error, FailureKind kind, long quotaStrikeCount) {
        if (kind == FailureKind.AUTH) {
            return dailyQuotaCooldown;
        }
        if (kind != FailureKind.QUOTA) {
            return cooldown;
        }
        String text = summarize(error).toLowerCase(Locale.ROOT);
        if (containsAny(text, "per day", "daily", "requests per day", "tokens per day", "rpd", "tpd", "insufficient credits", "402")) {
            return dailyQuotaCooldown;
        }
        if (quotaStrikeCount <= 1 && !quotaSoftCooldown.isZero()) {
            return quotaSoftCooldown;
        }
        return quotaCooldown;
    }

    /**
     * Status codes are matched as whole numbers: a Groq rate-limit message reads "Used 5758,
     * Requested 4011", and "4011" must not count as HTTP 401 (that disabled the provider for a day).
     */
    private static FailureKind classifyFailure(Throwable error) {
        String text = normalizeFailureText(summarize(error));
        if (containsCode(text, "401")
                || containsAny(text, "invalid api key", "authentication", "unauthorized", "permission denied")) {
            return FailureKind.AUTH;
        }
        if (containsCode(text, "429", "402") || containsAny(text,
                "rate limit", "rate limited", "too many requests", "quota",
                "insufficient credits", "otpm", "tpd", "rpd",
                "tokens per minute", "tokens per day", "output tokens",
                "request too large for model", "enforced limit")) {
            return FailureKind.QUOTA;
        }
        if (containsCode(text, "400") || containsAny(text, "bad request", "content policy", "safety")) {
            return FailureKind.FATAL_REQUEST;
        }
        if (containsCode(text, "403", "404", "410", "500", "502", "503", "504")
                || containsAny(text, "forbidden", "model not found", "no endpoints found", "no endpoint",
                "invalid model", "unsupported model", "end of life", "access denied", "network settings",
                "timeout", "timed out",
                "upstream", "overloaded", "unavailable", "connect", "connection", "reset",
                // A network failure on this machine is no reason to stop the chain: a local provider may still answer.
                "socketexception", "unreachable", "unknownhostexception", "no route to host", "broken pipe",
                "choices() is null", "choices is null", "nullpointerexception", "invalid provider output")) {
            return FailureKind.TRANSIENT;
        }
        return FailureKind.FATAL_REQUEST;
    }

    /** True when one of the codes appears as a whole number, not inside a longer one. */
    private static boolean containsCode(String text, String... codes) {
        for (String code : codes) {
            if (java.util.regex.Pattern.compile("(?<![0-9])" + code + "(?![0-9])").matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeFailureText(String raw) {
        return String.valueOf(raw)
                .toLowerCase(Locale.ROOT)
                .replace('_', ' ')
                .replace('-', ' ');
    }

    List<Map<String, Object>> snapshot() {
        Instant now = clock.instant();
        synchronized (providers) {
            return providers.stream().map(provider -> {
                ProviderMetrics value = metrics.get(provider.name());
                Instant blockedUntil = unavailableUntil.get(provider.name());
                Map<String, Object> row = new java.util.LinkedHashMap<>();
                row.put("provider", provider.name());
                row.put("model", provider.model());
                row.put("attempts", value.attempts.get());
                row.put("successes", value.successes.get());
                row.put("failures", value.failures.get());
                row.put("quotaFailures", value.quotaFailures.get());
                row.put("quotaStrikes", quotaStrikes.getOrDefault(provider.name(), new AtomicLong()).get());
                row.put("authFailures", value.authFailures.get());
                row.put("qualityRejections", value.qualityRejections.get());
                row.put("skippedDuringCooldown", value.skipped.get());
                row.put("lastLatencyMs", value.lastLatencyMs.get());
                row.put("averageLatencyMs", value.averageLatencyMs());
                row.put("maxLatencyMs", value.maxLatencyMs.get());
                row.put("coolingDown", blockedUntil != null && now.isBefore(blockedUntil));
                row.put("cooldownUntil", blockedUntil);
                row.put("lastFailureKind", value.lastFailureKind);
                row.put("lastFailureAt", value.lastFailureAt);
                row.put("lastSuccessAt", value.lastSuccessAt);
                return row;
            }).toList();
        }
    }

    enum FailureKind { QUOTA, AUTH, TRANSIENT, FATAL_REQUEST }

    private static final class ProviderMetrics {
        private final AtomicLong attempts = new AtomicLong();
        private final AtomicLong successes = new AtomicLong();
        private final AtomicLong failures = new AtomicLong();
        private final AtomicLong quotaFailures = new AtomicLong();
        private final AtomicLong authFailures = new AtomicLong();
        private final AtomicLong qualityRejections = new AtomicLong();
        private final AtomicLong skipped = new AtomicLong();
        private final AtomicLong completedAttempts = new AtomicLong();
        private final AtomicLong totalLatencyMs = new AtomicLong();
        private final AtomicLong lastLatencyMs = new AtomicLong();
        private final AtomicLong maxLatencyMs = new AtomicLong();
        private volatile String lastFailureKind;
        private volatile Instant lastFailureAt;
        private volatile Instant lastSuccessAt;
        private ProviderMetrics(String ignoredModel) {}

        private void recordLatency(long elapsedMs) {
            lastLatencyMs.set(elapsedMs);
            totalLatencyMs.addAndGet(elapsedMs);
            maxLatencyMs.accumulateAndGet(elapsedMs, Math::max);
            completedAttempts.incrementAndGet();
        }

        private long averageLatencyMs() {
            long completedCount = completedAttempts.get();
            return completedCount == 0 ? 0 : totalLatencyMs.get() / completedCount;
        }
    }

    private boolean deadlineReached(long generationStartedNanos) {
        return !generationDeadline.isZero()
                && Duration.ofNanos(System.nanoTime() - generationStartedNanos).compareTo(generationDeadline) >= 0;
    }

    private static boolean isLocalFallback(Provider provider) {
        return provider != null && "ollama".equalsIgnoreCase(provider.name());
    }

    private static boolean hasLocalFallbackAfter(List<Provider> attemptOrder, int index) {
        for (int next = index + 1; next < attemptOrder.size(); next++) {
            if (isLocalFallback(attemptOrder.get(next))) {
                return true;
            }
        }
        return false;
    }

    private static long elapsedMillis(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }

    static String summarize(Throwable error) {
        StringBuilder result = new StringBuilder();
        Throwable current = error;
        int depth = 0;
        while (current != null && depth++ < 5) {
            if (result.length() > 0) {
                result.append(" | cause=");
            }
            result.append(current.getClass().getSimpleName()).append(": ");
            if (current.getMessage() != null) {
                result.append(current.getMessage());
            }
            current = current.getCause();
        }
        return result.toString();
    }

    private static boolean containsAny(String text, String... fragments) {
        for (String fragment : fragments) {
            if (text.contains(fragment)) {
                return true;
            }
        }
        return false;
    }
}
