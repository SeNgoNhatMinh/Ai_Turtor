package com.ragapi.harness.turn;

import com.ragapi.dto.UnderstandingCheckAttempt;
import com.ragapi.dto.UnderstandingCheckPayload;
import com.ragapi.entity.AiMessage;
import com.ragapi.repository.AiMessageRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.function.Function;

/**
 * Reads and writes the learner turn state of a conversation. Writes compare-and-set on the
 * version and retry a few times; a failure is logged and reported, never thrown into the chat.
 * Logs carry ids and actions only, never message text.
 */
@Slf4j
@Service
public class LearnerTurnStateService {

    static final int MAX_WRITE_ATTEMPTS = 5;

    private final LearnerTurnStateRepository repository;
    private final AiMessageRepository messages;
    private final MongoTemplate mongoTemplate;
    private final TutorTurnPipelineSettings settings;
    private final Clock clock;

    @Autowired
    public LearnerTurnStateService(
            LearnerTurnStateRepository repository,
            AiMessageRepository messages,
            MongoTemplate mongoTemplate,
            TutorTurnPipelineSettings settings
    ) {
        this(repository, messages, mongoTemplate, settings, Clock.systemUTC());
    }

    LearnerTurnStateService(
            LearnerTurnStateRepository repository,
            AiMessageRepository messages,
            MongoTemplate mongoTemplate,
            TutorTurnPipelineSettings settings,
            Clock clock
    ) {
        this.repository = repository;
        this.messages = messages;
        this.mongoTemplate = mongoTemplate;
        this.settings = settings == null ? TutorTurnPipelineSettings.disabled() : settings;
        this.clock = clock;
    }

    public boolean enabled() {
        return settings.enabled();
    }

    /** The stored state, or the initial one (version 0) for a new or unreadable conversation. Never null. */
    public LearnerTurnState load(String conversationId) {
        if (isBlank(conversationId)) {
            return LearnerTurnState.initial(null);
        }
        try {
            return repository.find(conversationId).orElseGet(() -> LearnerTurnState.initial(conversationId));
        } catch (RuntimeException error) {
            log.warn("Turn state unavailable for conversationId={}; planning from an empty state: {}",
                    conversationId, error.getMessage());
            return LearnerTurnState.initial(conversationId);
        }
    }

    /**
     * Records what a turn did, after its answer was saved: call it once per turn with the saved
     * assistant message id. A retried turn id is a no-op; a turn planned before the newest applied
     * one records only its id. Also stamps the assistant message with the turn and the strategy states.
     */
    public TurnStateWrite applyTurn(TurnOutcome outcome) {
        if (!settings.enabled()) {
            return new TurnStateWrite(TurnStateWrite.Status.DISABLED, null);
        }
        if (outcome == null || isBlank(outcome.conversationId()) || isBlank(outcome.turnId())) {
            return new TurnStateWrite(TurnStateWrite.Status.SKIPPED, null);
        }
        TurnStateWrite write = write(outcome.conversationId(),
                current -> TurnStateTransitions.applyTurn(current, outcome, clock.instant()));
        stampMessage(outcome);
        log.info("Turn state {}: conversationId={}, turnId={}, action={}, delivered={}, askedItems={}, version={}",
                write.status(), outcome.conversationId(), outcome.turnId(), outcome.action(), outcome.delivered(),
                outcome.askedItems().size(), write.state() == null ? null : write.state().version());
        return write;
    }

    /**
     * Records a graded understanding-check answer. It closes the open item only when message id and
     * item index match; a wrong answer becomes the observed error. Recorded once per attempt id.
     */
    public TurnStateWrite recordAnswer(AnswerEvent event) {
        if (!settings.enabled()) {
            return new TurnStateWrite(TurnStateWrite.Status.DISABLED, null);
        }
        if (event == null || isBlank(event.conversationId()) || isBlank(event.messageId()) || event.itemIndex() < 1) {
            return new TurnStateWrite(TurnStateWrite.Status.SKIPPED, null);
        }
        TurnStateWrite write = write(event.conversationId(),
                current -> TurnStateTransitions.recordAnswer(current, event, clock.instant()));
        log.info("Turn state answer {}: conversationId={}, messageId={}, item={}, correct={}, version={}",
                write.status(), event.conversationId(), event.messageId(), event.itemIndex(), event.correct(),
                write.state() == null ? null : write.state().version());
        return write;
    }

    /**
     * The wrong answer a remediation request ("Ôn lại sau câu …") points at, read from the
     * student's own assistant message. Null when the message is not theirs, the attempt is unknown
     * or the answer was right.
     */
    public ObservedError resolveObservedError(String userId, String messageId, String attemptId) {
        if (isBlank(userId) || isBlank(messageId) || isBlank(attemptId)) {
            return null;
        }
        try {
            AiMessage message = messages.findById(messageId)
                    .filter(value -> userId.equals(value.getUserId()))
                    .orElse(null);
            if (message == null) {
                return null;
            }
            List<UnderstandingCheckAttempt> attempts = message.getUnderstandingCheckAttempts();
            UnderstandingCheckAttempt attempt = attempts == null ? null : attempts.stream()
                    .filter(value -> attemptId.equals(value.getAttemptId()))
                    .findFirst()
                    .orElse(null);
            if (attempt != null) {
                return Boolean.FALSE.equals(attempt.getCorrect())
                        ? observedError(attemptId, messageId, attempt.getQuizIndex() + 1,
                                attempt.getSelectedKey(), attempt.getCheck())
                        : null;
            }
            // Messages saved before multi-item checks keep the first item's answer on the message.
            if (attemptId.equals(message.getUnderstandingAttemptId())
                    && Boolean.FALSE.equals(message.getUnderstandingCorrect())) {
                return observedError(attemptId, messageId, 1, message.getUnderstandingSelectedKey(),
                        message.getUnderstandingCheck());
            }
            return null;
        } catch (RuntimeException error) {
            log.warn("Observed error unavailable for messageId={}: {}", messageId, error.getMessage());
            return null;
        }
    }

    static ObservedError observedError(
            String attemptId, String messageId, int itemIndex, String selectedKey, UnderstandingCheckPayload check) {
        String correctKey = check == null ? null : check.getCorrectKey();
        return new ObservedError(attemptId, messageId, itemIndex, selectedKey, correctKey,
                TurnText.clip(optionText(check, selectedKey), 240), TurnText.clip(optionText(check, correctKey), 240),
                check == null ? null : TurnText.clip(check.getQuestion(), 160));
    }

    private static String optionText(UnderstandingCheckPayload check, String key) {
        if (check == null || check.getOptions() == null || key == null) {
            return null;
        }
        return check.getOptions().stream()
                .filter(option -> option.getKey() != null && key.trim().equalsIgnoreCase(option.getKey().trim()))
                .map(UnderstandingCheckPayload.Option::getText)
                .findFirst()
                .orElse(null);
    }

    private TurnStateWrite write(String conversationId, Function<LearnerTurnState, TurnStateTransitions.Transition> change) {
        try {
            for (int attempt = 0; attempt < MAX_WRITE_ATTEMPTS; attempt++) {
                LearnerTurnState current = repository.find(conversationId)
                        .orElseGet(() -> LearnerTurnState.initial(conversationId));
                TurnStateTransitions.Transition transition = change.apply(current);
                if (transition.status() == TurnStateWrite.Status.DUPLICATE) {
                    return new TurnStateWrite(TurnStateWrite.Status.DUPLICATE, current);
                }
                if (repository.compareAndSet(conversationId, current.version(), transition.next())) {
                    return new TurnStateWrite(transition.status(), transition.next());
                }
            }
            log.warn("Turn state write gave up after {} conflicting attempts: conversationId={}",
                    MAX_WRITE_ATTEMPTS, conversationId);
            return new TurnStateWrite(TurnStateWrite.Status.CONFLICT, null);
        } catch (RuntimeException error) {
            log.warn("Turn state write failed for conversationId={}: {}", conversationId, error.getMessage());
            return new TurnStateWrite(TurnStateWrite.Status.FAILED, null);
        }
    }

    /** $set on the saved assistant message: never replaces it, so a concurrent answer record is kept. */
    private void stampMessage(TurnOutcome outcome) {
        if (isBlank(outcome.assistantMessageId()) || mongoTemplate == null) {
            return;
        }
        try {
            Update update = new Update()
                    .set("turnId", outcome.turnId())
                    .set("turnAction", outcome.action() == null ? null : outcome.action().name());
            StrategyTrace strategy = outcome.strategy();
            if (strategy != null && strategy.strategySelected()) {
                update.set("teachingStrategySelected", strategy.strategyCode())
                        .set("teachingStrategyDirectiveIncluded", strategy.directiveIncludedInActualPrompt())
                        .set("teachingStrategyDelivered", strategy.answerDelivered())
                        .set("teachingStrategyAdherence", strategy.adherenceObserved());
            }
            mongoTemplate.updateFirst(
                    Query.query(Criteria.where("_id").is(outcome.assistantMessageId())), update, AiMessage.class);
        } catch (RuntimeException error) {
            log.warn("Could not stamp the turn on messageId={}: {}", outcome.assistantMessageId(), error.getMessage());
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
