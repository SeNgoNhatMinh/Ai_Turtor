package com.ragapi.service.llm;

import com.ragapi.harness.context.CompiledPrompt;
import com.ragapi.harness.context.ContextOverflowException;
import com.ragapi.harness.context.PromptBudget;
import com.ragapi.harness.context.PromptSource;
import com.ragapi.harness.gateway.LlmRole;
import com.ragapi.harness.util.PromptBudgetExceededException;
import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.service.chat.ChatGenerationGate;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Runs one call over the provider chain from an immutable prompt source. Every attempt renders
 * the source for that provider's own budget; a provider that reports the prompt too large gets
 * one smaller rendering, and the next provider starts again from the source. Quota is checked
 * before anything is sent, a writer also needs room for its review, and a provider's "try again
 * in" is honoured once when it is short.
 */
@Slf4j
final class SourceGeneration {

    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    /** Turns a rendering into the text one provider receives: output-language wrapping, privacy masking. */
    @FunctionalInterface
    interface Finisher {
        String finish(String rendered, LlmProviderChain.Provider provider);
    }

    /** A writer's mandatory review: the providers that may run it and its completion budget. */
    record ReviewNeed(List<ProviderProfile> reviewers, int reviewerCompletionTokens) {
    }

    /**
     * @param requestedCompletionTokens completion tokens to ask for; 0 keeps the provider's own
     *                                  configured default (the String entry points)
     * @param localAfterDeadline        the String entry points' rule: past the cloud deadline only
     *                                  the local fallback is still tried
     */
    record Request(
            LlmRole role,
            String operation,
            String turnId,
            List<LlmProviderChain.Provider> order,
            int providersToSkip,
            PromptSource source,
            Finisher finisher,
            int requestedCompletionTokens,
            Predicate<String> acceptable,
            Instant deadline,
            boolean localAfterDeadline,
            ReviewNeed review
    ) {
    }

    record Outcome(
            String text,
            LlmProviderChain.Provider provider,
            ProviderProfile profile,
            CompiledPrompt compiled,
            String sentText,
            int sentTokens,
            int budgetTokens,
            int completionTokens,
            TokenUsage usage
    ) {
    }

    /** What happened so far; readable after a failure, for telemetry. */
    static final class Progress {
        int attempts;
        int renderings;
        final List<String> log = new ArrayList<>();
        ProviderProfile lastProfile;
        CompiledPrompt lastCompiled;
        int lastSentTokens;
        int lastBudgetTokens;
        int lastCompletionTokens;

        private void note(LlmProviderChain.Provider provider, String step) {
            log.add(provider.name() + ":" + step);
        }
    }

    private record Rendering(CompiledPrompt compiled, String text, int tokens, int budget) {
    }

    private enum Kind { SUCCESS, NEXT, OVERFLOW, QUOTA, DEFER, STOP }

    private record Step(Kind kind, Outcome outcome, Exception error, Instant notBefore) {
        static Step success(Outcome outcome) {
            return new Step(Kind.SUCCESS, outcome, null, null);
        }

        static Step next(Exception error) {
            return new Step(Kind.NEXT, null, error, null);
        }

        static Step overflow(RuntimeException error) {
            return new Step(Kind.OVERFLOW, null, error, null);
        }

        static Step quota() {
            return new Step(Kind.QUOTA, null, null, null);
        }

        static Step defer(Instant notBefore) {
            return new Step(Kind.DEFER, null, null, notBefore);
        }

        static Step stop() {
            return new Step(Kind.STOP, null, null, null);
        }
    }

    private record Deferred(LlmProviderChain.Provider provider, Instant notBefore) {
    }

    private final LlmProviderChain chain;
    private final Function<LlmProviderChain.Provider, ProviderProfile> profiles;
    private final QuotaLedger ledger;
    private final LlmLimitSettings settings;
    private final int maxAttempts;
    private final Duration rateLimitRetryCap;
    private final Clock clock;
    private final Sleeper sleeper;
    private final Supplier<TokenUsage> usageReader;
    private final Runnable usageReset;

    SourceGeneration(
            LlmProviderChain chain,
            Function<LlmProviderChain.Provider, ProviderProfile> profiles,
            QuotaLedger ledger,
            LlmLimitSettings settings,
            int maxAttempts,
            Duration rateLimitRetryCap,
            Clock clock,
            Sleeper sleeper,
            Supplier<TokenUsage> usageReader,
            Runnable usageReset
    ) {
        this.chain = chain;
        this.profiles = profiles;
        this.ledger = ledger;
        this.settings = settings;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.rateLimitRetryCap = rateLimitRetryCap == null ? Duration.ZERO : rateLimitRetryCap;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.sleeper = sleeper == null ? duration -> Thread.sleep(duration.toMillis()) : sleeper;
        this.usageReader = usageReader == null ? () -> null : usageReader;
        this.usageReset = usageReset == null ? () -> {} : usageReset;
    }

    Outcome run(Request request, Progress progress) throws Exception {
        List<LlmProviderChain.Provider> order = request.order();
        if (request.providersToSkip() >= order.size()) {
            throw new IllegalStateException("No alternate LLM provider is configured for quality fallback");
        }
        Exception lastFailure = null;
        RuntimeException overflow = null;
        boolean quotaRefused = false;
        List<Deferred> deferred = new ArrayList<>();
        for (int index = Math.max(0, request.providersToSkip()); index < order.size(); index++) {
            LlmProviderChain.Provider provider = order.get(index);
            if (pastDeadline(request) && !(request.localAfterDeadline() && LlmProviderChain.isLocal(provider))) {
                lastFailure = withSuppressed(new java.util.concurrent.TimeoutException(
                        "LLM generation deadline reached before " + provider.name()), lastFailure);
                if (request.localAfterDeadline() && localAfter(order, index)) {
                    continue;
                }
                break;
            }
            Step step = attempt(request, provider, progress, true);
            switch (step.kind()) {
                case SUCCESS -> {
                    return step.outcome();
                }
                case NEXT -> lastFailure = withSuppressed(step.error(), lastFailure);
                case OVERFLOW -> overflow = (RuntimeException) step.error();
                case QUOTA -> quotaRefused = true;
                case DEFER -> deferred.add(new Deferred(provider, step.notBefore()));
                case STOP -> index = order.size();
            }
        }
        deferred.sort(Comparator.comparing(Deferred::notBefore));
        for (Deferred waiting : deferred) {
            if (progress.attempts >= maxAttempts) {
                break;
            }
            Duration wait = Duration.between(clock.instant(), waiting.notBefore());
            if (!wait.isNegative() && !wait.isZero()) {
                if (!fitsDeadline(request, wait)) {
                    quotaRefused = true;
                    progress.note(waiting.provider(), "quota-wait-past-deadline");
                    continue;
                }
                progress.note(waiting.provider(), "quota-wait-" + wait.toMillis() + "ms");
                sleep(wait);
            }
            Step step = attempt(request, waiting.provider(), progress, false);
            switch (step.kind()) {
                case SUCCESS -> {
                    return step.outcome();
                }
                case NEXT -> lastFailure = withSuppressed(step.error(), lastFailure);
                case OVERFLOW -> overflow = (RuntimeException) step.error();
                case QUOTA, DEFER -> quotaRefused = true;
                case STOP -> {
                    return fail(lastFailure, quotaRefused, overflow, request);
                }
            }
        }
        return fail(lastFailure, quotaRefused, overflow, request);
    }

    private Outcome fail(Exception lastFailure, boolean quotaRefused, RuntimeException overflow, Request request)
            throws Exception {
        if (lastFailure != null) {
            throw lastFailure;
        }
        if (quotaRefused) {
            throw new QuotaUnavailableException(request.role().name(), groups(request), request.review() == null
                    ? "every group is at its limit"
                    : "no group can take this call and its mandatory review");
        }
        if (overflow != null) {
            throw overflow;
        }
        throw new IllegalStateException("All configured LLM providers are cooling down");
    }

    /** One provider, with at most one smaller rendering and one short rate-limit wait. */
    private Step attempt(Request request, LlmProviderChain.Provider provider, Progress progress, boolean mayDefer)
            throws Exception {
        ProviderProfile profile = profiles.apply(provider);
        int completion = request.requestedCompletionTokens() > 0
                ? profile.completionTokens(request.requestedCompletionTokens(),
                        settings.completionBudgetCeiling(request.role()), settings.maxOutputTokens())
                : 0;
        // The String entry points send the provider's configured default: reserve that much.
        int reservedCompletion = completion > 0 ? completion
                : profile.completionTokens(settings.maxOutputTokens(), null, settings.maxOutputTokens());
        int budget = profile.inputBudgetTokens(reservedCompletion);
        boolean reRendered = false;
        boolean rateLimitRetried = false;
        String holdOwner = request.role() == LlmRole.REVIEWER ? request.turnId() : null;
        while (true) {
            if (progress.attempts >= maxAttempts) {
                return Step.stop();
            }
            if (budget <= 0) {
                progress.note(provider, "overflow-no-room");
                return Step.overflow(new ContextOverflowException(request.source().purpose(), 0, Math.max(0, budget),
                        List.of("window")));
            }
            Rendering rendering;
            try {
                rendering = render(request, provider, profile, budget, progress);
            } catch (ContextOverflowException | PromptBudgetExceededException tooLarge) {
                progress.note(provider, "overflow");
                return Step.overflow(tooLarge);
            }
            progress.lastProfile = profile;
            progress.lastCompiled = rendering.compiled();
            progress.lastSentTokens = rendering.tokens();
            progress.lastBudgetTokens = rendering.budget();
            progress.lastCompletionTokens = completion;
            QuotaLedger.Limit limit = settings.quotaLimit(profile);
            int need = rendering.tokens() + reservedCompletion;
            Duration wait = ledger.waitFor(profile.quotaGroup(), limit, need, 0, holdOwner);
            if (wait == null) {
                progress.note(provider, "quota-request-above-limit");
                return Step.quota();
            }
            if (!wait.isZero()) {
                if (mayDefer && fitsDeadline(request, wait)) {
                    progress.note(provider, "quota-deferred");
                    return Step.defer(clock.instant().plus(wait));
                }
                progress.note(provider, "quota-busy");
                return Step.quota();
            }
            ReviewHold reviewHold = null;
            if (request.review() != null) {
                try {
                    reviewHold = reviewRoom(request, profile, rendering.tokens(), reservedCompletion, need);
                } catch (QuotaUnavailableException noReviewRoom) {
                    // Another writer group may leave the review room: try the next provider.
                    progress.note(provider, "review-quota-unavailable");
                    return Step.quota();
                }
            }
            QuotaLedger.Reservation reservation = ledger.tryReserve(profile.quotaGroup(), limit, need, holdOwner);
            if (reservation == null) {
                progress.note(provider, "quota-busy");
                return mayDefer ? Step.defer(clock.instant().plusSeconds(1)) : Step.quota();
            }
            progress.attempts++;
            usageReset.run();
            long startedNanos = System.nanoTime();
            try {
                chain.checkCancelled();
                String text = provider.generate(rendering.text(), completion);
                chain.checkCancelled();
                long elapsedMs = elapsedMillis(startedNanos);
                TokenUsage usage = usageReader.get();
                ledger.settle(reservation, usage == null || usage.totalTokenCount() == null ? 0 : usage.totalTokenCount());
                if (request.acceptable() != null && !request.acceptable().test(text)) {
                    chain.recordQualityRejection(provider, elapsedMs);
                    progress.note(provider, "quality-rejected");
                    return Step.next(new IllegalStateException(
                            "Provider returned an answer rejected by the quality gate: " + provider.name()));
                }
                chain.recordSuccess(provider, elapsedMs);
                if (reviewHold != null && reviewHold.now()) {
                    ledger.hold(request.turnId(), reviewHold.group(), reviewHold.tokens(), holdExpiry(request));
                }
                progress.note(provider, "ok");
                return Step.success(new Outcome(text, provider, profile, rendering.compiled(), rendering.text(),
                        rendering.tokens(), rendering.budget(), completion, usage));
            } catch (ChatGenerationGate.GenerationCancelledException cancelled) {
                ledger.release(reservation);
                throw cancelled;
            } catch (Exception error) {
                long elapsedMs = elapsedMillis(startedNanos);
                String errorText = LlmProviderChain.summarize(error);
                if (!reRendered && PromptTokenBudget.inputExceedsReportedLimit(errorText)) {
                    ledger.release(reservation);
                    int smaller = smallerBudget(rendering, reservedCompletion,
                            PromptTokenBudget.reportedLimitAndRequested(errorText));
                    log.warn("LLM prompt exceeded the provider's limit; rendering again for it: provider={}, tokens {} -> budget {}",
                            provider.name(), rendering.tokens(), smaller);
                    progress.note(provider, "oversize-rerender");
                    reRendered = true;
                    budget = smaller;
                    continue;
                }
                LlmProviderChain.FailureKind kind = LlmProviderChain.classify(error);
                if (kind == LlmProviderChain.FailureKind.QUOTA) {
                    // A refused request was not counted by the provider.
                    ledger.release(reservation);
                    Duration providerWait = RateLimitHints.retryAfter(errorText);
                    if (providerWait != null) {
                        ledger.blockUntil(profile.quotaGroup(), clock.instant().plus(providerWait));
                    }
                    if (!rateLimitRetried && providerWait != null
                            && providerWait.compareTo(rateLimitRetryCap) <= 0
                            && fitsDeadline(request, providerWait)
                            && progress.attempts < maxAttempts) {
                        progress.note(provider, "rate-limited-retry-" + providerWait.toMillis() + "ms");
                        rateLimitRetried = true;
                        sleep(providerWait);
                        continue;
                    }
                    chain.recordFailure(provider, error, elapsedMs, providerWait);
                    progress.note(provider, "rate-limited");
                    return Step.next(error);
                }
                if (kind == LlmProviderChain.FailureKind.FATAL_REQUEST) {
                    ledger.release(reservation);
                } else {
                    // A timed-out or broken call may still have been counted.
                    ledger.settle(reservation, need);
                }
                chain.recordFailure(provider, error, elapsedMs, null);
                progress.note(provider, kind.name().toLowerCase(java.util.Locale.ROOT));
                if (kind == LlmProviderChain.FailureKind.FATAL_REQUEST) {
                    throw error;
                }
                return Step.next(error);
            }
        }
    }

    /**
     * Renders the source for this provider, then finishes it (wrapping, masking). When the
     * finished text is over budget, renders again with less room, at most three times.
     */
    private Rendering render(Request request, LlmProviderChain.Provider provider, ProviderProfile profile,
                             int budget, Progress progress) {
        int room = budget;
        int tokens = 0;
        for (int pass = 0; pass < 3 && room > 0; pass++) {
            CompiledPrompt compiled = request.source().render(new PromptBudget(room, profile.counter()));
            progress.renderings++;
            String text = request.finisher() == null ? compiled.text() : request.finisher().finish(compiled.text(), provider);
            tokens = profile.counter().count(text);
            if (tokens <= budget) {
                return new Rendering(compiled, text, tokens, budget);
            }
            room -= tokens - budget + 1;
        }
        throw new ContextOverflowException(request.source().purpose(), tokens, budget, List.of("finished-prompt"));
    }

    private record ReviewHold(String group, int tokens, boolean now) {
    }

    /**
     * Finds a reviewer group that can take the review before the deadline, counting this writer's
     * own tokens when it shares the group. Fails before the writer runs when none can.
     */
    private ReviewHold reviewRoom(Request request, ProviderProfile writer, int writerPromptTokens,
                                  int writerCompletion, int writerNeed) {
        ReviewNeed review = request.review();
        if (review.reviewers() == null || review.reviewers().isEmpty()) {
            return null;
        }
        Instant deadline = deadline(request);
        Instant now = clock.instant();
        ReviewHold best = null;
        Duration bestWait = null;
        Set<String> seen = new HashSet<>();
        List<String> tried = new ArrayList<>();
        for (ProviderProfile reviewer : review.reviewers()) {
            if (!seen.add(reviewer.quotaGroup())) {
                continue;
            }
            tried.add(reviewer.quotaGroup());
            int reviewerCompletion = reviewer.completionTokens(review.reviewerCompletionTokens(),
                    settings.completionBudgetCeiling(LlmRole.REVIEWER), settings.maxOutputTokens());
            // The review reads the evidence and the lesson: at most the writer's prompt plus its output,
            // and never more than the reviewer may be sent.
            int reviewInput = Math.min(writerPromptTokens + writerCompletion,
                    Math.max(1, reviewer.inputBudgetTokens(reviewerCompletion)));
            int reviewTokens = reviewInput + reviewerCompletion;
            QuotaLedger.Limit limit = settings.quotaLimit(reviewer);
            if (!limit.known()) {
                return new ReviewHold(reviewer.quotaGroup(), reviewTokens, false);
            }
            int sameGroup = reviewer.quotaGroup().equals(writer.quotaGroup()) ? writerNeed : 0;
            Duration wait = ledger.waitFor(reviewer.quotaGroup(), limit, reviewTokens, sameGroup, null);
            if (wait == null || now.plus(wait).isAfter(deadline)) {
                continue;
            }
            if (bestWait == null || wait.compareTo(bestWait) < 0) {
                bestWait = wait;
                best = new ReviewHold(reviewer.quotaGroup(), reviewTokens, wait.isZero());
            }
        }
        if (best == null) {
            throw new QuotaUnavailableException(request.role().name(), tried,
                    "no reviewer group can take the mandatory review before the deadline");
        }
        return best;
    }

    /** One smaller budget from the provider's own Limit and Requested counts. */
    static int smallerBudget(Rendering rendering, int completion, int[] limitRequested) {
        int current = rendering.budget();
        int target;
        if (limitRequested == null || limitRequested[1] <= 0) {
            target = rendering.tokens() * 3 / 4;
        } else {
            int limit = limitRequested[0];
            int requested = limitRequested[1];
            // The provider may count the completion budget in "Requested": fit either reading.
            int byRatio = (int) Math.floor(rendering.tokens() * (double) limit / requested);
            int byCompletion = limit - completion;
            target = (int) Math.floor(Math.min(byRatio, byCompletion) * 0.9d);
        }
        return Math.min(current - 1, target);
    }

    private static Exception withSuppressed(Exception error, Exception previous) {
        if (previous != null && previous != error) {
            error.addSuppressed(previous);
        }
        return error;
    }

    private boolean pastDeadline(Request request) {
        return !clock.instant().isBefore(deadline(request));
    }

    private boolean fitsDeadline(Request request, Duration wait) {
        return !clock.instant().plus(wait).isAfter(deadline(request));
    }

    private Instant deadline(Request request) {
        return request.deadline() != null ? request.deadline() : Instant.MAX;
    }

    /** A review hold lapses at the turn's deadline, and never later than a few minutes from now. */
    private Instant holdExpiry(Request request) {
        Instant cap = clock.instant().plus(QuotaLedger.WINDOW.multipliedBy(3));
        Instant deadline = deadline(request);
        return deadline.isBefore(cap) ? deadline : cap;
    }

    private static boolean localAfter(List<LlmProviderChain.Provider> order, int index) {
        for (int next = index + 1; next < order.size(); next++) {
            if (LlmProviderChain.isLocal(order.get(next))) {
                return true;
            }
        }
        return false;
    }

    private List<String> groups(Request request) {
        List<String> groups = new ArrayList<>();
        for (LlmProviderChain.Provider provider : request.order()) {
            String group = profiles.apply(provider).quotaGroup();
            if (!groups.contains(group)) {
                groups.add(group);
            }
        }
        return groups;
    }

    private void sleep(Duration wait) throws InterruptedException {
        try {
            sleeper.sleep(wait);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        }
        chain.checkCancelled();
    }

    private static long elapsedMillis(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }
}
