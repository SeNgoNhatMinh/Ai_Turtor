package com.ragapi.service.chat;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.harness.curriculum.CourseIndexedChunkLoader;
import com.ragapi.harness.curriculum.CourseCurriculumOverviewService;
import com.ragapi.harness.review.AdaptiveLearningReviewService;

import com.ragapi.harness.HarnessCollections;
import com.ragapi.dto.RagQueryIntent;
import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.dto.UnderstandingCheckResultResponse;
import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.repository.AiConversationRepository;
import com.ragapi.repository.AiMessageRepository;
import com.ragapi.repository.ClassSectionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiConversationServiceUnderstandingCheckTest {

    private AiConversationRepository conversationRepository;
    private AiMessageRepository messageRepository;
    private CourseCurriculumOverviewService curriculumOverviewService;
    private MongoTemplate mongoTemplate;
    private CourseIndexedChunkLoader indexedChunkLoader;
    private AiConversationService service;

    @BeforeEach
    void setUp() {
        conversationRepository = mock(AiConversationRepository.class);
        messageRepository = mock(AiMessageRepository.class);
        curriculumOverviewService = mock(CourseCurriculumOverviewService.class);
        mongoTemplate = mock(MongoTemplate.class);
        indexedChunkLoader = mock(CourseIndexedChunkLoader.class);
        service = new AiConversationService(
                conversationRepository,
                messageRepository,
                curriculumOverviewService,
                mock(AdaptiveLearningReviewService.class),
                mock(ClassSectionRepository.class),
                mock(RealtimeEventService.class),
                mongoTemplate,
                indexedChunkLoader
        );
        when(conversationRepository.findByIdAndUserId("conversation-1", "student-1"))
                .thenReturn(Optional.of(AiConversation.builder()
                        .id("conversation-1")
                        .userId("student-1")
                        .build()));
        when(messageRepository.save(any(AiMessage.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void practiceCanRecoverTheLastSelectedLessonBeyondCompactChatHistory() {
        when(conversationRepository.findByIdAndUserId("conversation-1", "student-1"))
                .thenReturn(Optional.of(AiConversation.builder()
                        .id("conversation-1").userId("student-1").courseId("CEA201").build()));
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc("conversation-1"))
                .thenReturn(List.of(
                        AiMessage.builder().role("STUDENT")
                                .content("Tôi muốn tìm hiểu về Bài 2: Cache Memory").build(),
                        AiMessage.builder().role("ASSISTANT")
                                .content("Danh sách chương của môn học").build(),
                        AiMessage.builder().role("STUDENT")
                                .content("cho tôi bài tập luyện tập").build()));

        assertEquals("Bài 2: Cache Memory",
                service.latestSelectedLessonTopic("conversation-1", "student-1", "CEA201"));
        assertEquals(null, service.latestSelectedLessonTopic("conversation-1", "student-1", "PFP191"));
    }

    @Test
    void compactHistoryRetainsTheRealStudentTopicAfterAutomaticQuizReviews() {
        AiMessage topic = AiMessage.builder().role("STUDENT")
                .content("Tôi đang học về Web Container và servlet lifecycle").build();
        AiMessage automatic = AiMessage.builder().role("STUDENT")
                .content("Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.").build();
        AiMessage reply = AiMessage.builder().role("ASSISTANT")
                .content("## 1. Chỗ điền\n- Chỗ 1: Chưa đúng.").build();
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc("conversation-1"))
                .thenReturn(List.of(topic, reply, automatic, reply, automatic, reply, automatic, reply));

        String classifier = service.buildRecentTutorContextForClassifier("conversation-1", "student-1");
        String generator = service.buildRecentTutorContext("conversation-1", "student-1");

        assertTrue(classifier.contains("Student topic: Tôi đang học về Web Container và servlet lifecycle"));
        assertTrue(generator.contains("Student topic: Tôi đang học về Web Container và servlet lifecycle"));
        assertFalse(classifier.contains("Student topic: Học sinh đã nộp"));
        assertFalse(classifier.contains("Hãy sửa bài"));
    }

    @Test
    void deletingConversationDetachesPreservedLearningRecords() {
        service.deleteConversation("conversation-1", "student-1");

        verify(messageRepository).deleteByConversationId("conversation-1");
        verify(conversationRepository).deleteByIdAndUserId("conversation-1", "student-1");
        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq(HarnessCollections.HANDOFFS));
        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq(HarnessCollections.ANSWER_REVIEWS));
        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq("harness_logs"));
        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq(HarnessCollections.SESSIONS));
        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq(HarnessCollections.SESSION_SUMMARIES));
    }

    @Test
    void savedAnswerSortsAfterItsQuestionAtMongoMillisecondPrecision() {
        service.saveExchangeWithMessages("student-1", "conversation-1", null, null,
                "Servlet là gì?", "Servlet là thành phần Java xử lý HTTP.", null);

        org.mockito.ArgumentCaptor<AiMessage> saved = org.mockito.ArgumentCaptor.forClass(AiMessage.class);
        verify(messageRepository, org.mockito.Mockito.times(2)).save(saved.capture());
        AiMessage question = saved.getAllValues().get(0);
        AiMessage answer = saved.getAllValues().get(1);
        assertEquals("STUDENT", question.getRole());
        assertEquals("ASSISTANT", answer.getRole());
        // Mongo keeps milliseconds only: the answer must still be later after truncation.
        assertTrue(answer.getCreatedAt().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)
                .isAfter(question.getCreatedAt().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)));
    }

    @Test
    void practiceAnswerKeyIsStoredApartFromTheVisibleAnswer() {
        String lesson = "## 1. Bài giảng\njspInit chạy một lần.\n\n## 2. Bài tập có hướng dẫn\n- jspInit chạy ____ lần";
        String answer = com.ragapi.harness.practice.PracticeAnswerKey.append(lesson, List.of(
                new com.ragapi.harness.practice.PracticeAnswerKey.Item(1, "một", List.of("1"), "một lần")));

        service.saveExchangeWithMessages("student-1", "conversation-1", null, null,
                "jspInit là gì?", answer, null);

        org.mockito.ArgumentCaptor<AiMessage> saved = org.mockito.ArgumentCaptor.forClass(AiMessage.class);
        verify(messageRepository, org.mockito.Mockito.times(2)).save(saved.capture());
        AiMessage assistant = saved.getAllValues().get(1);
        assertEquals(lesson, assistant.getContent());
        assertEquals(com.ragapi.harness.practice.PracticeAnswerKey.payload(answer), assistant.getPracticeAnswerKey());
    }

    @Test
    void practiceReviewFindsTheLessonOfTheSubmittedExerciseWithItsKey() {
        when(conversationRepository.findByIdAndUserId("conversation-1", "student-1"))
                .thenReturn(Optional.of(AiConversation.builder()
                        .id("conversation-1").userId("student-1").courseId("PRJ301").build()));
        AiMessage older = AiMessage.builder().role("ASSISTANT").practiceAnswerKey("key-old")
                .content("## 1. jspInit\nBài cũ.\n\n## 2. Bài tập có hướng dẫn\n- jspInit chạy ____ lần").build();
        AiMessage newer = AiMessage.builder().role("ASSISTANT").practiceAnswerKey("key-new")
                .content("## 1. jspDestroy\nBài mới.\n\n## 2. Bài tập có hướng dẫn\n- jspDestroy dọn ____").build();
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc("conversation-1"))
                .thenReturn(List.of(older, newer));

        AiConversationService.PracticeReviewSource matched = service.practiceReviewSource(
                "conversation-1", "student-1", "PRJ301", "## 2. Bài tập có hướng dẫn\n- jspInit chạy   ____ lần");
        AiConversationService.PracticeReviewSource fallback = service.practiceReviewSource(
                "conversation-1", "student-1", "PRJ301", "");

        assertEquals("key-old", matched.keyPayload());
        assertTrue(matched.lesson().contains("Bài cũ."));
        assertEquals("key-new", fallback.keyPayload());
        assertEquals(AiConversationService.PracticeReviewSource.NONE,
                service.practiceReviewSource("conversation-1", "student-1", "CEA201", ""));
    }

    @Test
    void messageHistoryBreaksTimestampTiesWithStudentBeforeAssistant() {
        when(messageRepository.findByConversationId(eq("conversation-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.getMessages("conversation-1", "student-1", 0, 20);

        org.mockito.ArgumentCaptor<Pageable> pageable = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(messageRepository).findByConversationId(eq("conversation-1"), pageable.capture());
        // createdAt ASC, then role DESC: STUDENT sorts ahead of ASSISTANT on equal timestamps.
        assertEquals(AiMessageRepository.CHRONOLOGICAL, pageable.getValue().getSort());
    }

    @Test
    void openingWelcomeIsRefreshedToCurrentCurriculumOnRead() {
        AiConversation conversation = AiConversation.builder()
                .id("conversation-1").userId("student-1").courseId("CEA201").build();
        when(conversationRepository.findByIdAndUserId("conversation-1", "student-1"))
                .thenReturn(Optional.of(conversation));
        AiMessage staleOpening = AiMessage.builder()
                .id("opening-1").conversationId("conversation-1").userId("student-1")
                .role("ASSISTANT").proactive(true)
                .content("Lời chào cũ: đoạn syllabus thô, thiếu mục chủ đề")
                .build();
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc("conversation-1"))
                .thenReturn(List.of(staleOpening));
        when(curriculumOverviewService.newChatWelcomeMarkdown("CEA201")).thenReturn("Lời chào mới theo curriculum");
        when(messageRepository.findByConversationId(eq("conversation-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(staleOpening)));

        service.getMessages("conversation-1", "student-1", 0, 20);

        assertEquals("Lời chào mới theo curriculum", staleOpening.getContent());
        verify(messageRepository).save(staleOpening);
    }

    @Test
    void gradesOnceAndKeepsTheFirstSelectionOnRetry() {
        AiMessage message = understandingMessage();
        when(messageRepository.findByIdAndConversationIdAndUserId(
                "assistant-1", "conversation-1", "student-1"))
                .thenReturn(Optional.of(message));

        UnderstandingCheckResultResponse first = service.recordUnderstandingCheck(
                "conversation-1", "assistant-1", "student-1", "C");
        UnderstandingCheckResultResponse retry = service.recordUnderstandingCheck(
                "conversation-1", "assistant-1", "student-1", "B");

        assertFalse(first.isCorrect());
        assertEquals("INCORRECT", first.getStatus());
        assertEquals("Gọi ViewResolver", first.getCorrectOptionText());
        assertEquals("C", retry.getSelectedKey());
        assertEquals(first.getAttemptId(), retry.getAttemptId());
    }

    @Test
    void gradedCheckCreditsTheStrategyThatExplainedItOnce() {
        var strategies = mock(com.ragapi.harness.behavior.StrategyExperimentService.class);
        service.setStrategyExperiments(strategies);
        AiMessage message = understandingMessage();
        message.setTeachingStrategy("VISUAL_EXAMPLES");
        when(conversationRepository.findByIdAndUserId("conversation-1", "student-1"))
                .thenReturn(Optional.of(AiConversation.builder()
                        .id("conversation-1").userId("student-1").courseId("PRJ301").build()));
        when(messageRepository.findByIdAndConversationIdAndUserId(
                "assistant-1", "conversation-1", "student-1"))
                .thenReturn(Optional.of(message));

        UnderstandingCheckResultResponse first = service.recordUnderstandingCheck(
                "conversation-1", "assistant-1", "student-1", "B");
        service.recordUnderstandingCheck("conversation-1", "assistant-1", "student-1", "C");

        // Credited once, with the outcome of the first (only graded) answer.
        verify(strategies, org.mockito.Mockito.times(1))
                .recordCheck("student-1", "PRJ301", "VISUAL_EXAMPLES", first.isCorrect());
        verify(strategies, org.mockito.Mockito.times(1))
                .recordCheck(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void recordsEachQuizItemSeparately() {
        AiMessage message = AiMessage.builder()
                .id("assistant-1")
                .conversationId("conversation-1")
                .userId("student-1")
                .role("ASSISTANT")
                .content("""
                        ## Kiểm tra hiểu

                        Q1.
                        Câu một là gì?
                        A. Một
                        B. Hai
                        Đáp án đúng: B
                        Giải thích: Vì hai.

                        Q2.
                        Câu hai là gì?
                        A. Một
                        B. Hai
                        Đáp án đúng: A
                        Giải thích: Vì một.
                        """)
                .build();
        when(messageRepository.findByIdAndConversationIdAndUserId(
                "assistant-1", "conversation-1", "student-1"))
                .thenReturn(Optional.of(message));

        UnderstandingCheckResultResponse second = service.recordUnderstandingCheck(
                "conversation-1", "assistant-1", "student-1", "B", 1);

        assertEquals(1, second.getQuizIndex());
        assertEquals("INCORRECT", second.getStatus());
        assertEquals("B", second.getSelectedKey());
        // Item 2 is stored on its own attempt; item 1 stays unanswered and the
        // legacy singular fields (item 1) are untouched.
        assertEquals(2, message.getUnderstandingCheckAttempts().size());
        assertEquals(null, message.getUnderstandingCheckAttempts().get(0).getSelectedKey());
        assertEquals("B", message.getUnderstandingCheckAttempts().get(1).getSelectedKey());
        assertEquals(false, message.getUnderstandingCheckAttempts().get(1).getCorrect());
        assertEquals(null, message.getUnderstandingSelectedKey());
    }

    @Test
    void gradesTheClickedTextEvenWhenTheClientShowedAnotherOrder() {
        // 2026-12-08: the student clicked the right text, shown as B in the model's order,
        // while the server's shuffled copy has that text under another key.
        AiMessage message = understandingMessage();
        when(messageRepository.findByIdAndConversationIdAndUserId(
                "assistant-1", "conversation-1", "student-1"))
                .thenReturn(Optional.of(message));

        UnderstandingCheckResultResponse result = service.recordUnderstandingCheck(
                "conversation-1", "assistant-1", "student-1", "B", 0, "Gọi ViewResolver");

        assertTrue(result.isCorrect());
        assertEquals(result.getCorrectKey(), result.getSelectedKey());
    }

    @Test
    void historyShowsTheQuizInGradedOrderWithoutKeysEvenAfterAnAnswer() {
        AiMessage message = understandingMessage();
        message.setUnderstandingSelectedKey("A");
        message.setUnderstandingCorrect(false);
        when(messageRepository.findByConversationId(eq("conversation-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(message)));

        var history = service.getMessages("conversation-1", "student-1", 0, 20);
        String content = history.getMessages().get(0).getContent();
        var shown = com.ragapi.harness.util.UnderstandingCheckExtractor.extractAll(content);
        var graded = com.ragapi.harness.util.UnderstandingCheckExtractor.extractAll(message.getContent());

        assertFalse(content.contains("Đáp án"));
        assertFalse(content.contains("Giải thích"));
        assertEquals(graded.get(0).getOptions(), shown.get(0).getOptions());
    }

    @Test
    void buildsRemediationIntentFromTheOriginatingEvidence() {
        AiMessage message = understandingMessage();
        message.setUnderstandingAttemptId("attempt-1");
        // A graded wrong answer always records the chosen option (B is correct).
        message.setUnderstandingSelectedKey("A");
        message.setUnderstandingCorrect(false);
        message.setSourceEvidence(List.of(RagSourceEvidence.builder()
                .materialId("material-1")
                .chunkId("chunk-1")
                .build()));
        when(messageRepository.findById("assistant-1")).thenReturn(Optional.of(message));

        RagQueryIntent intent = service.buildUnderstandingRemediationIntent(
                "assistant-1", "attempt-1", "student-1", "fallback");

        assertEquals(List.of("material-1"), intent.getSourceMaterialIds());
        assertEquals(List.of("chunk-1"), intent.getSourceChunkIds());
        assertEquals("Khi controller trả về home, Spring làm gì?", intent.getRetrievalQuery());
    }

    @Test
    void openingACourseChatLoadsThatCoursesStoredExcerpts() {
        when(conversationRepository.findByUserIdAndCourseId(eq("student-1"), eq("PRJ301"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.listConversations("student-1", "PRJ301", 0, 20);
        service.listConversations("student-1", "PRJ301", 0, 20);

        verify(indexedChunkLoader, org.mockito.Mockito.times(2)).loadCourse("PRJ301");
    }

    private AiMessage understandingMessage() {
        return AiMessage.builder()
                .id("assistant-1")
                .conversationId("conversation-1")
                .userId("student-1")
                .role("ASSISTANT")
                .content("""
                        ## Kiểm tra hiểu
                        Câu hỏi: Khi controller trả về home, Spring làm gì?
                        A. Trả view trực tiếp
                        B. Gọi ViewResolver
                        C. Trả lỗi 404
                        Đáp án: B
                        Giải thích: Spring phân giải tên view.
                        """)
                .build();
    }
}
