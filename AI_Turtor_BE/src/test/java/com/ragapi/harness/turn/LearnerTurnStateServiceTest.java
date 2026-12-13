package com.ragapi.harness.turn;

import com.ragapi.dto.UnderstandingCheckAttempt;
import com.ragapi.dto.UnderstandingCheckPayload;
import com.ragapi.entity.AiMessage;
import com.ragapi.repository.AiMessageRepository;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LearnerTurnStateServiceTest {

    private static final String CONV = "conv-1";
    private static final Instant T0 = Instant.parse("2026-12-13T08:00:00Z");

    private final InMemoryLearnerTurnStateRepository repository = new InMemoryLearnerTurnStateRepository();
    private final AiMessageRepository messages = mock(AiMessageRepository.class);
    private final MongoTemplate mongoTemplate = mock(MongoTemplate.class);
    private final LearnerTurnStateService service = new LearnerTurnStateService(repository, messages, mongoTemplate,
            TutorTurnPipelineSettings.enabledForTest(), Clock.fixed(T0, ZoneOffset.UTC));

    private static TurnOutcome turn(String turnId, long base, Instant plannedAt, TutorAction action,
                                    String messageId, TurnOutcome.AskedItem... asked) {
        return new TurnOutcome(CONV, turnId, base, plannedAt, action, "Khóa ngoại", true, messageId,
                List.of(asked), null, null, null);
    }

    private static TurnOutcome.AskedItem probeItem(int index) {
        return new TurnOutcome.AskedItem(PendingItem.Kind.PROBE, index, "Câu " + index);
    }

    private static AnswerEvent answer(String messageId, int item, String attemptId, boolean correct) {
        return new AnswerEvent(CONV, messageId, item, attemptId, correct, correct ? "B" : "A", "B",
                correct ? "Đúng" : "Sai", "Đúng", "Khóa ngoại tham chiếu gì?");
    }

    @Test
    void aDeliveredProbeBecomesThePendingItem() {
        TurnStateWrite write = service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));

        assertThat(write.status()).isEqualTo(TurnStateWrite.Status.APPLIED);
        LearnerTurnState state = service.load(CONV);
        assertThat(state.version()).isEqualTo(1);
        assertThat(state.lastTurnId()).isEqualTo("t1");
        assertThat(state.lastAction()).isEqualTo(TutorAction.EXPLAIN);
        assertThat(state.pendingItem().itemId()).isEqualTo("msg-1#1");
        assertThat(state.pendingItem().kind()).isEqualTo(PendingItem.Kind.PROBE);
        assertThat(state.pendingItem().askedAtVersion()).isEqualTo(1);
    }

    @Test
    void aRetriedTurnIsANoOp() {
        TurnOutcome outcome = turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1));
        service.applyTurn(outcome);

        TurnStateWrite retry = service.applyTurn(outcome);

        assertThat(retry.status()).isEqualTo(TurnStateWrite.Status.DUPLICATE);
        assertThat(service.load(CONV).version()).isEqualTo(1);
    }

    @Test
    void anOlderTurnCompletingLateDoesNotBringBackItsPendingItem() {
        TurnOutcome older = turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1));
        TurnOutcome newer = turn("t2", 0, T0.plusSeconds(5), TutorAction.TEACH_LESSON, "msg-2", probeItem(1));
        service.applyTurn(newer);

        TurnStateWrite late = service.applyTurn(older);

        assertThat(late.status()).isEqualTo(TurnStateWrite.Status.STALE);
        LearnerTurnState state = service.load(CONV);
        assertThat(state.lastTurnId()).isEqualTo("t2");
        assertThat(state.lastAction()).isEqualTo(TutorAction.TEACH_LESSON);
        assertThat(state.pendingItem().messageId()).isEqualTo("msg-2");
        assertThat(state.appliedTurnIds()).containsExactly("t2", "t1");
        assertThat(service.applyTurn(older).status()).isEqualTo(TurnStateWrite.Status.DUPLICATE);
    }

    @Test
    void aTurnPlannedFromAnOlderVersionIsStale() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));
        service.applyTurn(turn("t2", 1, T0.plusSeconds(5), TutorAction.EXPLAIN, "msg-2", probeItem(1)));

        TurnStateWrite late = service.applyTurn(turn("t0", 0, T0.plusSeconds(9), TutorAction.HINT, null));

        assertThat(late.status()).isEqualTo(TurnStateWrite.Status.STALE);
        assertThat(service.load(CONV).lastTurnId()).isEqualTo("t2");
    }

    @Test
    void anAnswerRecordedWhileATurnWasWrittenDoesNotMakeThatTurnStale() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));
        // t2 is planned from version 1, then the student answers the probe (version 2).
        service.recordAnswer(answer("msg-1", 1, "attempt-1", true));

        TurnStateWrite write = service.applyTurn(turn("t2", 1, T0.plusSeconds(5), TutorAction.EXPLAIN, "msg-2",
                probeItem(1)));

        assertThat(write.status()).isEqualTo(TurnStateWrite.Status.APPLIED);
        assertThat(service.load(CONV).pendingItem().messageId()).isEqualTo("msg-2");
    }

    @Test
    void concurrentTurnsLeaveTheLaterPlannedOneInPlace() throws Exception {
        for (int round = 0; round < 20; round++) {
            InMemoryLearnerTurnStateRepository shared = new InMemoryLearnerTurnStateRepository();
            LearnerTurnStateService racing = new LearnerTurnStateService(shared, messages, mongoTemplate,
                    TutorTurnPipelineSettings.enabledForTest(), Clock.fixed(T0, ZoneOffset.UTC));
            TurnOutcome first = new TurnOutcome("conv-" + round, "a", 0, T0, TutorAction.EXPLAIN, "A", true,
                    "msg-a", List.of(probeItem(1)), null, null, null);
            TurnOutcome second = new TurnOutcome("conv-" + round, "b", 0, T0.plusMillis(1), TutorAction.EXPLAIN,
                    "B", true, "msg-b", List.of(probeItem(1)), null, null, null);
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<TurnStateWrite> one = pool.submit(() -> {
                    start.await();
                    return racing.applyTurn(first);
                });
                Future<TurnStateWrite> two = pool.submit(() -> {
                    start.await();
                    return racing.applyTurn(second);
                });
                start.countDown();
                List<TurnStateWrite.Status> statuses = List.of(
                        one.get(5, TimeUnit.SECONDS).status(), two.get(5, TimeUnit.SECONDS).status());

                assertThat(statuses).doesNotContain(TurnStateWrite.Status.CONFLICT, TurnStateWrite.Status.FAILED);
                LearnerTurnState state = racing.load("conv-" + round);
                assertThat(state.version()).isEqualTo(2);
                assertThat(state.lastTurnId()).isEqualTo("b");
                assertThat(state.pendingItem().messageId()).isEqualTo("msg-b");
                assertThat(state.appliedTurnIds()).containsExactlyInAnyOrder("a", "b");
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void aLostCompareAndSetIsRetriedOnTheNewState() {
        AtomicBoolean interfered = new AtomicBoolean();
        LearnerTurnStateRepository interfering = new LearnerTurnStateRepository() {
            @Override
            public Optional<LearnerTurnState> find(String conversationId) {
                return repository.find(conversationId);
            }

            @Override
            public boolean compareAndSet(String conversationId, long expectedVersion, LearnerTurnState next) {
                if (interfered.compareAndSet(false, true)) {
                    // Another writer records an answer between this writer's read and its write.
                    LearnerTurnState other = TurnStateTransitions.recordAnswer(LearnerTurnState.initial(CONV),
                            answer("msg-0", 1, "attempt-0", false), T0).next();
                    repository.compareAndSet(conversationId, 0L, other);
                }
                return repository.compareAndSet(conversationId, expectedVersion, next);
            }
        };
        LearnerTurnStateService retrying = new LearnerTurnStateService(interfering, messages, mongoTemplate,
                TutorTurnPipelineSettings.enabledForTest(), Clock.fixed(T0, ZoneOffset.UTC));

        TurnStateWrite write = retrying.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));

        assertThat(write.status()).isEqualTo(TurnStateWrite.Status.APPLIED);
        LearnerTurnState state = repository.find(CONV).orElseThrow();
        assertThat(state.version()).isEqualTo(2);
        assertThat(state.lastObservedError().attemptId()).isEqualTo("attempt-0");
        assertThat(state.pendingItem().messageId()).isEqualTo("msg-1");
    }

    @Test
    void aWriterThatKeepsLosingGivesUpWithoutThrowing() {
        LearnerTurnStateRepository alwaysTaken = new LearnerTurnStateRepository() {
            @Override
            public Optional<LearnerTurnState> find(String conversationId) {
                return Optional.empty();
            }

            @Override
            public boolean compareAndSet(String conversationId, long expectedVersion, LearnerTurnState next) {
                return false;
            }
        };
        LearnerTurnStateService losing = new LearnerTurnStateService(alwaysTaken, messages, mongoTemplate,
                TutorTurnPipelineSettings.enabledForTest(), Clock.fixed(T0, ZoneOffset.UTC));

        assertThat(losing.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, null)).status())
                .isEqualTo(TurnStateWrite.Status.CONFLICT);
    }

    @Test
    void aFailingStoreNeitherThrowsNorBlocksPlanning() {
        LearnerTurnStateRepository broken = new LearnerTurnStateRepository() {
            @Override
            public Optional<LearnerTurnState> find(String conversationId) {
                throw new IllegalStateException("mongo down");
            }

            @Override
            public boolean compareAndSet(String conversationId, long expectedVersion, LearnerTurnState next) {
                throw new IllegalStateException("mongo down");
            }
        };
        LearnerTurnStateService failing = new LearnerTurnStateService(broken, messages, mongoTemplate,
                TutorTurnPipelineSettings.enabledForTest(), Clock.fixed(T0, ZoneOffset.UTC));

        assertThat(failing.load(CONV)).isEqualTo(LearnerTurnState.initial(CONV));
        assertThat(failing.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, null)).status())
                .isEqualTo(TurnStateWrite.Status.FAILED);
        assertThat(failing.recordAnswer(answer("msg-1", 1, "a1", true)).status())
                .isEqualTo(TurnStateWrite.Status.FAILED);
    }

    @Test
    void anAnswerToAnotherMessageLeavesThePendingItemOpen() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));

        service.recordAnswer(answer("msg-0", 1, "attempt-old", true));
        assertThat(service.load(CONV).pendingItem().itemId()).isEqualTo("msg-1#1");

        service.recordAnswer(answer("msg-1", 2, "attempt-other-item", true));
        assertThat(service.load(CONV).pendingItem().itemId()).isEqualTo("msg-1#1");

        service.recordAnswer(answer("msg-1", 1, "attempt-1", false));
        LearnerTurnState state = service.load(CONV);
        assertThat(state.hasPending()).isFalse();
        assertThat(state.lastObservedError().attemptId()).isEqualTo("attempt-1");
        assertThat(state.lastObservedError().selectedKey()).isEqualTo("A");
        assertThat(state.lastObservedError().correctKey()).isEqualTo("B");
        assertThat(state.lastObservedError().selectedOption()).isEqualTo("Sai");
    }

    @Test
    void theNextQuizItemBecomesPendingWhenTheFirstIsAnswered() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1), probeItem(2)));

        service.recordAnswer(answer("msg-1", 1, "attempt-1", true));

        assertThat(service.load(CONV).pendingItem().itemId()).isEqualTo("msg-1#2");
    }

    @Test
    void anAnswerIsRecordedOncePerAttempt() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));
        service.recordAnswer(answer("msg-1", 1, "attempt-1", false));
        long version = service.load(CONV).version();

        TurnStateWrite again = service.recordAnswer(answer("msg-1", 1, "attempt-1", false));

        assertThat(again.status()).isEqualTo(TurnStateWrite.Status.DUPLICATE);
        assertThat(service.load(CONV).version()).isEqualTo(version);
    }

    @Test
    void aCorrectRetryOfTheSameItemClearsItsError() {
        service.recordAnswer(answer("msg-1", 1, "attempt-1", false));
        assertThat(service.load(CONV).lastObservedError()).isNotNull();

        service.recordAnswer(answer("msg-1", 1, "attempt-2", true));

        assertThat(service.load(CONV).lastObservedError()).isNull();
    }

    @Test
    void aReteachConsumesTheErrorItAimedAt() {
        service.recordAnswer(answer("msg-1", 1, "attempt-1", false));

        service.applyTurn(new TurnOutcome(CONV, "t2", 1, T0, TutorAction.RETEACH, "Khóa ngoại", true, "msg-2",
                List.of(probeItem(1)), null, "attempt-1", null));

        LearnerTurnState state = service.load(CONV);
        assertThat(state.lastObservedError()).isNull();
        assertThat(state.pendingItem().messageId()).isEqualTo("msg-2");
    }

    @Test
    void aCheckedAttemptClosesTheItemItAnswered() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));

        service.applyTurn(new TurnOutcome(CONV, "t2", 1, T0.plusSeconds(5), TutorAction.CHECK_ATTEMPT, null, true,
                "msg-2", List.of(), "msg-1#1", null, null));

        assertThat(service.load(CONV).hasPending()).isFalse();
    }

    @Test
    void hintsRaiseTheHintLevelUntilANewQuestionIsAsked() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));
        service.applyTurn(turn("t2", 1, T0.plusSeconds(1), TutorAction.HINT, "msg-2"));
        service.applyTurn(turn("t3", 2, T0.plusSeconds(2), TutorAction.HINT, "msg-3"));
        assertThat(service.load(CONV).hintLevel()).isEqualTo(2);
        assertThat(service.load(CONV).pendingItem().itemId()).isEqualTo("msg-1#1");

        service.applyTurn(turn("t4", 3, T0.plusSeconds(3), TutorAction.EXPLAIN, "msg-4", probeItem(1)));

        assertThat(service.load(CONV).hintLevel()).isZero();
        assertThat(service.load(CONV).pendingItem().itemId()).isEqualTo("msg-4#1");
    }

    @Test
    void anOpenQuestionStopsCountingOnceTheConversationMovesOn() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));
        service.applyTurn(turn("t2", 1, T0.plusSeconds(1), TutorAction.RECAP, "msg-2"));
        service.applyTurn(turn("t3", 2, T0.plusSeconds(2), TutorAction.RECAP, "msg-3"));
        assertThat(service.load(CONV).hasPending()).isTrue();

        service.applyTurn(turn("t4", 3, T0.plusSeconds(3), TutorAction.RECAP, "msg-4"));

        assertThat(service.load(CONV).hasPending()).isFalse();
    }

    @Test
    void anUndeliveredTurnOnlyRecordsItsId() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1", probeItem(1)));

        service.applyTurn(new TurnOutcome(CONV, "t2", 1, T0.plusSeconds(1), TutorAction.TEACH_LESSON, "Index", false,
                "msg-2", List.of(probeItem(1)), null, null, null));

        LearnerTurnState state = service.load(CONV);
        assertThat(state.lastTurnId()).isEqualTo("t1");
        assertThat(state.lastAction()).isEqualTo(TutorAction.EXPLAIN);
        assertThat(state.pendingItem().itemId()).isEqualTo("msg-1#1");
        assertThat(state.appliedTurnIds()).containsExactly("t1", "t2");
    }

    @Test
    void switchedOffItStoresNothing() {
        LearnerTurnStateRepository untouched = mock(LearnerTurnStateRepository.class);
        LearnerTurnStateService off = new LearnerTurnStateService(untouched, messages, mongoTemplate,
                TutorTurnPipelineSettings.disabled(), Clock.fixed(T0, ZoneOffset.UTC));

        assertThat(off.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, "msg-1")).status())
                .isEqualTo(TurnStateWrite.Status.DISABLED);
        assertThat(off.recordAnswer(answer("msg-1", 1, "a", true)).status())
                .isEqualTo(TurnStateWrite.Status.DISABLED);
        verifyNoInteractions(untouched, mongoTemplate);
    }

    @Test
    void theSavedMessageIsStampedWithTheTurnAndTheFourStrategyStates() {
        StrategyTrace trace = StrategyTrace.of("STEP_BY_STEP", true, true, "1. Bước một\n2. Bước hai");

        service.applyTurn(new TurnOutcome(CONV, "t1", 0, T0, TutorAction.EXPLAIN, "Index", true, "msg-1",
                List.of(), null, null, trace));

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).updateFirst(query.capture(), update.capture(), eq(AiMessage.class));
        assertThat(query.getValue().getQueryObject().get("_id")).isEqualTo("msg-1");
        Document set = (Document) update.getValue().getUpdateObject().get("$set");
        assertThat(set).containsEntry("turnId", "t1")
                .containsEntry("turnAction", "EXPLAIN")
                .containsEntry("teachingStrategySelected", "STEP_BY_STEP")
                .containsEntry("teachingStrategyDirectiveIncluded", true)
                .containsEntry("teachingStrategyDelivered", true)
                .containsEntry("teachingStrategyAdherence", true);
    }

    @Test
    void anUnsavedTurnStampsNoMessage() {
        service.applyTurn(turn("t1", 0, T0, TutorAction.EXPLAIN, null));

        verify(mongoTemplate, never()).updateFirst(any(Query.class), any(Update.class), eq(AiMessage.class));
    }

    @Test
    void theErrorARemediationPointsAtIsReadFromTheStudentsOwnMessage() {
        UnderstandingCheckPayload check = new UnderstandingCheckPayload(
                "Khóa ngoại tham chiếu gì?",
                List.of(
                        new UnderstandingCheckPayload.Option("A", "Khóa chính của bảng cha"),
                        new UnderstandingCheckPayload.Option("B", "Khóa của bảng được tham chiếu")),
                "B",
                null);
        List<UnderstandingCheckAttempt> attempts = new ArrayList<>();
        attempts.add(UnderstandingCheckAttempt.builder().quizIndex(0).attemptId("attempt-ok").check(check)
                .selectedKey("B").correct(true).build());
        attempts.add(UnderstandingCheckAttempt.builder().quizIndex(1).attemptId("attempt-wrong").check(check)
                .selectedKey("A").correct(false).build());
        AiMessage message = AiMessage.builder().id("msg-1").userId("student-1").role("ASSISTANT")
                .understandingCheckAttempts(attempts).build();
        when(messages.findById("msg-1")).thenReturn(Optional.of(message));

        ObservedError error = service.resolveObservedError("student-1", "msg-1", "attempt-wrong");

        assertThat(error.itemIndex()).isEqualTo(2);
        assertThat(error.selectedKey()).isEqualTo("A");
        assertThat(error.correctKey()).isEqualTo("B");
        assertThat(error.selectedOption()).isEqualTo("Khóa chính của bảng cha");
        assertThat(error.correctOption()).isEqualTo("Khóa của bảng được tham chiếu");
        assertThat(error.concept()).isEqualTo("Khóa ngoại tham chiếu gì?");
        assertThat(service.resolveObservedError("student-1", "msg-1", "attempt-ok")).isNull();
        assertThat(service.resolveObservedError("someone-else", "msg-1", "attempt-wrong")).isNull();
        assertThat(service.resolveObservedError("student-1", "msg-1", "unknown")).isNull();
    }

    @Test
    void anOutcomeTakesTheDeliveredQuizItemsAsOpenQuestions() {
        TurnPlan plan = new TurnPlan("t1", TutorAction.EXPLAIN, "Khóa ngoại", "goal", null, null, "MEDIUM", "next",
                null, null, TurnPlan.AwaitStudent.ANSWER_PROBE, true, false, false, false, 0L, "rules", List.of());
        String answer = """
                ## Giải thích
                Khóa ngoại tham chiếu khóa chính của bảng khác.

                ## Kiểm tra hiểu

                Q1.
                Khóa ngoại tham chiếu gì?
                A. Một cột bất kỳ
                B. Khóa chính của bảng khác
                Đáp án đúng: B
                Giải thích: Theo định nghĩa.
                """;

        TurnOutcome outcome = TurnOutcome.of(plan, T0, CONV, "msg-9", true, answer, null);

        assertThat(outcome.askedItems()).containsExactly(
                new TurnOutcome.AskedItem(PendingItem.Kind.PROBE, 1, "Khóa ngoại tham chiếu gì?"));
        assertThat(TurnOutcome.of(plan, T0, CONV, "msg-9", false, answer, null).askedItems()).isEmpty();
    }
}
