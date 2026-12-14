package com.ragapi.harness.routing;

import com.ragapi.dto.AiQueryRequest;
import com.ragapi.dto.AiQueryResponse;
import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.harness.behavior.plan.StudentLearningContext;
import com.ragapi.harness.behavior.plan.StudentLearningContextService;
import com.ragapi.harness.behavior.plan.TeachingOrchestrator;
import com.ragapi.harness.codementor.CodeMentorService;
import com.ragapi.harness.curriculum.CourseCurriculumOverviewService;
import com.ragapi.harness.directive.PedagogicalDirectiveService;
import com.ragapi.harness.gateway.CourseAnswerGateway;
import com.ragapi.harness.handoff.MentorEscalationService;
import com.ragapi.harness.improve.ImprovePlanService;
import com.ragapi.harness.learning.LearningPathGroundingService;
import com.ragapi.harness.memory.StudentCourseMemoryService;
import com.ragapi.harness.session.TutorSessionService;
import com.ragapi.harness.trace.HarnessLogService;
import com.ragapi.harness.turn.InMemoryLearnerTurnStateRepository;
import com.ragapi.harness.turn.LearnerTurnState;
import com.ragapi.harness.turn.LearnerTurnStateService;
import com.ragapi.harness.turn.TurnPlan;
import com.ragapi.harness.turn.TurnPlanner;
import com.ragapi.harness.turn.TutorAction;
import com.ragapi.harness.turn.TutorTurnPipelineSettings;
import com.ragapi.repository.AiMessageRepository;
import com.ragapi.service.chat.AiConversationService;
import com.ragapi.service.chat.ChatGenerationGate;
import com.ragapi.service.student.StudentDailyQuestionQuotaService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * A chat request through {@link TutorQueryService#query} with the turn pipeline switched on: the rule
 * planner and the learner state are real, the answer service and storage are stubs. The first question
 * is planned as a shareable explanation; the student's next message ("gợi ý") meets the probe that
 * answer left open, so it is planned as a hint about that item and never takes the shared path.
 */
class TutorQueryPlannedTurnTest {

    private static final String STUDENT = "student-1";
    private static final String COURSE = "PFP191";
    private static final String CONVERSATION = "conv-1";
    private static final String ANSWER_WITH_PROBE = """
            ## Lệnh continue

            Lệnh continue bỏ qua phần còn lại của lần lặp hiện tại và chuyển sang lần lặp tiếp theo.

            ## Kiểm tra hiểu

            Q1. Sau lệnh continue, vòng lặp while làm gì tiếp theo?
            A. Kết thúc vòng lặp ngay lập tức
            B. Quay lại kiểm tra điều kiện của vòng lặp
            C. Chạy các lệnh nằm sau vòng lặp
            D. Dừng chương trình
            Đáp án đúng: B
            Giải thích: Lệnh continue quay lại kiểm tra điều kiện.""";
    private static final String HINT = "Gợi ý: sau continue, phần còn lại của lần lặp có chạy không? Vậy vòng while quay lại đâu?";

    private final CourseAnswerGateway answers = mock(CourseAnswerGateway.class);
    private final AiConversationService conversations = mock(AiConversationService.class);
    private final LearnerTurnStateService states = new LearnerTurnStateService(new InMemoryLearnerTurnStateRepository(),
            mock(AiMessageRepository.class), mock(MongoTemplate.class), TutorTurnPipelineSettings.enabledForTest());
    private final TutorQueryService service = service();

    @Test
    void aFirstQuestionIsSharedThenAHintAboutItsProbeIsPlannedForThisStudentOnly() throws Exception {
        when(answers.askPlannedTurn(anyString(), eq(COURSE), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(answer(ANSWER_WITH_PROBE), answer(HINT));
        saves("assistant-1", "assistant-2");
        // The second turn has a conversation to read; that history is this student's own context.
        when(conversations.buildRecentTutorContext(eq(CONVERSATION), eq(STUDENT)))
                .thenReturn("", "Student: Giải thích lệnh continue\nTutor: (bài về continue)");

        ResponseEntity<?> first = service.query(request("Giải thích lệnh continue trong vòng lặp while"), STUDENT,
                "Student", "s@example.com", null, null);

        ArgumentCaptor<TurnPlan> firstPlan = ArgumentCaptor.forClass(TurnPlan.class);
        verify(answers).askPlannedTurn(eq("Giải thích lệnh continue trong vòng lặp while"), eq(COURSE), any(),
                isNull(), isNull(), eq("EXPLAIN_CONCEPT"), isNull(), isNull(), firstPlan.capture());
        assertEquals(TutorAction.EXPLAIN, firstPlan.getValue().action());
        assertTrue(firstPlan.getValue().shareable(), "a standalone first question may be shared, without personal context");
        assertEquals("ANSWERED", ((AiQueryResponse) first.getBody()).getOutcome());
        LearnerTurnState afterFirst = states.load(CONVERSATION);
        assertEquals("assistant-1#1", afterFirst.pendingItem().itemId(), "the delivered probe is the open question");

        ResponseEntity<?> second = service.query(request("Cho em gợi ý với, em bí quá"), STUDENT,
                "Student", "s@example.com", null, null);

        ArgumentCaptor<TurnPlan> secondPlan = ArgumentCaptor.forClass(TurnPlan.class);
        ArgumentCaptor<String> learnerContexts = ArgumentCaptor.forClass(String.class);
        verify(answers, org.mockito.Mockito.times(2)).askPlannedTurn(anyString(), eq(COURSE), any(), any(),
                learnerContexts.capture(), any(), any(), any(), secondPlan.capture());
        TurnPlan hint = secondPlan.getAllValues().get(1);
        String hintLearnerContext = learnerContexts.getAllValues().get(1);
        assertTrue(hintLearnerContext != null && hintLearnerContext.contains("Recent session history"),
                "a turn that is not shareable is written with this student's context, not as a shared answer");
        assertEquals(TutorAction.HINT, hint.action());
        assertEquals("assistant-1#1", hint.respondsTo().itemId());
        assertFalse(hint.shareable(), "an open question makes the turn this student's own");
        assertEquals(afterFirst.version(), hint.baseStateVersion());
        assertEquals(HINT, ((AiQueryResponse) second.getBody()).getAnswer());
        LearnerTurnState afterHint = states.load(CONVERSATION);
        assertEquals(1, afterHint.hintLevel());
        assertEquals("assistant-1#1", afterHint.pendingItem().itemId(), "a hint leaves the question open");
        // Neither turn went down the previous answer paths.
        verify(answers, never()).askWithConfidence(any(), any(), any(), any(), any());
        verify(answers, never()).askSharedWithStrategy(any(), any(), any(), any(), any(), any());
        verify(answers, never()).askWithPersonalizedTutorContext(any(), any(), any(), any(), any(), any(), any(), any());
        verifyNoMoreInteractions(answers);
    }

    @Test
    void withTheFlagOffTheRequestTakesThePreviousPathAndWritesNoTurnState() throws Exception {
        service.setTurnPipelineSettings(TutorTurnPipelineSettings.disabled());
        when(answers.askWithConfidence(anyString(), eq(COURSE), any(), any(), any())).thenReturn(answer(ANSWER_WITH_PROBE));
        saves("assistant-1");

        service.query(request("Giải thích lệnh continue trong vòng lặp while"), STUDENT, "Student", "s@example.com",
                null, null);

        verify(answers).askWithConfidence(eq("Giải thích lệnh continue trong vòng lặp while"), eq(COURSE), any(),
                eq("EXPLAIN_CONCEPT"), isNull());
        verify(answers, never()).askPlannedTurn(any(), any(), any(), any(), any(), any(), any(), any(), any());
        assertNull(states.load(CONVERSATION).pendingItem());
        assertEquals(0L, states.load(CONVERSATION).version());
    }

    // ---- fixture ----

    private TutorQueryService service() {
        StudentQuestionNormalizationService normalization = mock(StudentQuestionNormalizationService.class);
        when(normalization.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        PedagogicalDirectiveService directives = mock(PedagogicalDirectiveService.class);
        when(directives.resolveTutorGuidance(any(), any(), any()))
                .thenReturn(new PedagogicalDirectiveService.TutorGuidanceSnapshot("STANDARD", ""));
        StudentLearningContextService learning = mock(StudentLearningContextService.class);
        when(learning.resolve(any(), any(), any(), any(), any(), any(), any())).thenReturn(StudentLearningContext.EMPTY);
        TeachingOrchestrator orchestrator = mock(TeachingOrchestrator.class);
        when(orchestrator.promptBlock(any())).thenReturn("");
        StudentCourseMemoryService memory = mock(StudentCourseMemoryService.class);
        when(memory.buildTutorContext(any(), any())).thenReturn("");
        when(conversations.buildRecentTutorContext(any(), any())).thenReturn("");
        when(conversations.buildRecentUnderstandingSignals(any(), any())).thenReturn("");
        TutorQueryService queries = new TutorQueryService(answers, mock(MentorEscalationService.class), conversations,
                memory, mock(CodeMentorService.class), mock(IntentClassifierService.class),
                mock(StudentDailyQuestionQuotaService.class), normalization, directives, orchestrator, learning,
                mock(TutorSessionService.class), mock(ImprovePlanService.class), mock(LearningPathGroundingService.class),
                mock(CourseCurriculumOverviewService.class), null, mock(HarnessLogService.class),
                new ChatGenerationGate());
        queries.setTurnPipelineSettings(TutorTurnPipelineSettings.enabledForTest());
        queries.setTurnPlanner(TurnPlanner.rulesOnly());
        queries.setLearnerTurnStates(states);
        return queries;
    }

    private void saves(String... assistantMessageIds) {
        var stub = when(conversations.saveExchangeWithMessages(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()));
        for (int index = 0; index < assistantMessageIds.length; index++) {
            stub = stub.thenReturn(new AiConversationService.SavedExchange(CONVERSATION, "user-" + (index + 1),
                    assistantMessageIds[index]));
        }
    }

    private static AiQueryRequest request(String question) {
        AiQueryRequest request = new AiQueryRequest();
        request.setQuestion(question);
        request.setCourseId(COURSE);
        request.setClassId("PFP191-01");
        request.setConversationId(CONVERSATION);
        request.setHarnessMode("RAG");
        return request;
    }

    private static CourseRagAnswer answer(String markdown) {
        return CourseRagAnswer.builder()
                .answer(markdown)
                .confidence(0.9)
                .sources(List.of("Python textbook"))
                .sourceEvidence(List.of())
                .groundingType("COURSE_MATERIAL")
                .escalationRecommended(false)
                .build();
    }
}
