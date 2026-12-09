package com.ragapi.harness.codementor;
import com.ragapi.harness.behavior.StrategyExperimentService;
import com.ragapi.harness.directive.PedagogicalDirectiveService;
import com.ragapi.harness.memory.StudentCourseMemoryService;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.service.chat.AiConversationService;
import com.ragapi.service.llm.OpenRouterChatService;

import com.ragapi.dto.CodeMentorRequest;
import com.ragapi.dto.CodeMentorResponse;
import com.ragapi.harness.entity.StudentCourseMemory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CodeMentorServiceTest {

    @Mock
    private OpenRouterChatService chatService;
    @Mock
    private StudentCourseMemoryService memoryService;
    @Mock
    private AiConversationService conversationService;
    @Mock
    private CanonicalTutorAnswerCacheService answerCacheService;
    @Mock
    private PedagogicalDirectiveService directiveService;
    @Mock
    private StrategyExperimentService strategyExperiments;

    @Test
    void storesVietnameseQuestionTogetherWithCodeSnippet() {
        CodeMentorRequest request = new CodeMentorRequest();
        request.setStudentId("student-1");
        request.setCourseId("PRO192");
        request.setClassId("SE1840");
        request.setQuestion("Đoạn Java sau bị lỗi gì? Hãy hướng dẫn em tự sửa.");
        request.setCode("int x = \"10\";");

        StudentCourseMemory memory = new StudentCourseMemory();
        memory.setWeakTopics(new ArrayList<>());
        when(chatService.generate(any())).thenReturn("Biến int không thể nhận trực tiếp một String.");
        when(directiveService.resolveSupportLevel("student-1", "PRO192", "SE1840"))
                .thenReturn("STANDARD");
        when(directiveService.buildTutorContext("student-1", "PRO192", "SE1840"))
                .thenReturn("");
        lenient().when(memoryService.getOrCreateMemory("student-1", "PRO192")).thenReturn(memory);
        when(conversationService.saveExchangeWithMessages(
                eq("student-1"), any(), eq("PRO192"), eq("SE1840"), any(), any(), any(),
                eq("CODE"), any(), any(), any(), any(), any()))
                .thenReturn(new AiConversationService.SavedExchange(
                        "conversation-1", "user-message-1", "assistant-message-1"));

        CodeMentorResponse response = new CodeMentorService(
                chatService, memoryService, conversationService, answerCacheService, directiveService).mentor(request);

        ArgumentCaptor<String> storedQuestion = ArgumentCaptor.forClass(String.class);
        verify(memoryService).recordInteraction(
                eq("student-1"),
                eq("PRO192"),
                eq("SE1840"),
                storedQuestion.capture(),
                any()
        );

        String value = storedQuestion.getValue();
        assertTrue(value.contains("Đoạn Java sau bị lỗi gì? Hãy hướng dẫn em tự sửa."));
        assertTrue(value.contains("Code/error log:"));
        assertTrue(value.contains("int x = \"10\";"));
        assertEquals(-1, value.indexOf('\uFFFD'));
        assertEquals("conversation-1", response.getConversationId());
        assertEquals("user-message-1", response.getUserMessageId());
        assertEquals("assistant-message-1", response.getAssistantMessageId());
        assertEquals("STANDARD", response.getSupportLevel());
    }

    private static final String TRACE_QUESTION = """
            Code Mentor: class Node { int info; Node next; }
            void mystery(Node p) {
                if (p == null) return;
                mystery(p.next);
                if (p.info % 2 == 0) System.out.print(p.info + " ");
            }
            kết quả in ra màn hình là gì""";

    @Test
    void outputQuestionIsTaughtAsATraceWithAStrategyAndACheckAndIsNotCached() {
        CodeMentorRequest request = new CodeMentorRequest();
        request.setStudentId("student-1");
        request.setCourseId("CSD201");
        request.setClassId("SE1840");
        request.setQuestion(TRACE_QUESTION);

        StrategyExperimentService.StrategyChoice choice = new StrategyExperimentService.StrategyChoice(
                "CODE_WALKTHROUGH", "Phân tích code", true,
                "AI đang áp dụng cách giảng này với bạn lần đầu để biết cách nào hợp với bạn nhất.",
                "Apply CODE_WALKTHROUGH: walk through code line-by-line.");
        when(strategyExperiments.chooseForCode("student-1", "CSD201")).thenReturn(choice);
        StudentCourseMemory memory = new StudentCourseMemory();
        memory.setWeakTopics(new ArrayList<>());
        lenient().when(memoryService.getOrCreateMemory("student-1", "CSD201")).thenReturn(memory);
        when(directiveService.resolveSupportLevel(any(), any(), any())).thenReturn("STANDARD");
        when(directiveService.buildTutorContext(any(), any(), any())).thenReturn("");
        when(chatService.generate(any())).thenReturn("""
                ## 1. Đoạn code làm gì
                Hàm đi tới cuối danh sách rồi in khi quay lui.
                ## 2. Cách trace từng bước
                ```java
                void mystery(Node p) {
                    if (p == null) return;
                }
                ```
                ## 3. Bạn thử trace tiếp
                Bạn ghi tiếp bảng call stack.
                ## 4. Chủ đề nên ôn lại
                Đệ quy.
                ## Kiểm tra hiểu
                Câu hỏi: Với danh sách 5 -> 4 -> 3 -> 2 -> 1, hàm in ra gì?
                A. 2 4
                B. 4 2
                C. 5 3 1
                Đáp án: A
                Giải thích: In khi quay lui nên thứ tự bị đảo.
                """);
        when(conversationService.saveExchangeWithMessages(
                eq("student-1"), any(), eq("CSD201"), eq("SE1840"), any(), any(), any(),
                eq("CODE"), any(), any(), any(), any(), any()))
                .thenReturn(new AiConversationService.SavedExchange("c-1", "u-1", "a-1"));

        CodeMentorService service = new CodeMentorService(
                chatService, memoryService, conversationService, answerCacheService, directiveService);
        service.setStrategyExperiments(strategyExperiments);
        CodeMentorResponse response = service.mentor(request);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(chatService).generate(prompt.capture());
        String sent = prompt.getValue();
        assertTrue(sent.contains("LEARNING-FIRST RULES"));
        assertTrue(sent.contains("## 2. Cách trace từng bước"));
        assertFalse(sent.contains("## 4. Gợi ý sửa"), "a correct trace exercise gets no fix section");
        assertTrue(sent.contains("[CODE_WALKTHROUGH]"));
        assertTrue(sent.contains("## Kiểm tra hiểu"));
        assertFalse(sent.contains("and what it would print/output"));

        verify(answerCacheService, never()).lookupCodeAnswer(any(), any(), any(), any());
        verify(answerCacheService, never()).storeCodeAnswer(any(), any(), any(), any(), any());

        ArgumentCaptor<String> savedAnswer = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<AiConversationService.TeachingStrategyTag> tag =
                ArgumentCaptor.forClass(AiConversationService.TeachingStrategyTag.class);
        verify(conversationService).saveExchangeWithMessages(
                eq("student-1"), any(), eq("CSD201"), eq("SE1840"), any(), savedAnswer.capture(), any(),
                eq("CODE"), any(), any(), any(), eq("AI_GENERAL_KNOWLEDGE"), tag.capture());
        assertEquals("CODE_WALKTHROUGH", tag.getValue().code());
        assertTrue(savedAnswer.getValue().contains("    if (p == null) return;"),
                "indentation inside code fences is kept");
        assertEquals("CODE_WALKTHROUGH", response.getTeachingStrategy());
        assertEquals(Boolean.TRUE, response.getTeachingStrategyExploring());
    }

    @Test
    void debugQuestionKeepsTheFixSectionButNeverAsksForTheOutput() {
        String block = CodeMentorService.learningFirstBlock(null, false);

        assertTrue(block.contains("## 4. Gợi ý sửa"));
        assertTrue(block.contains("Leave this heading out when the code is correct"));
        assertTrue(block.contains("Never state the final printed output"));
        assertFalse(block.contains("PRIMARY TEACHING STRATEGY"));
    }

    @Test
    void detectsOutputQuestionsFromTheWordingNotFromCodeThatPrints() {
        assertTrue(CodeMentorService.isOutputPredictionQuestion(TRACE_QUESTION));
        assertTrue(CodeMentorService.isOutputPredictionQuestion("What does this method print?"));
        assertFalse(CodeMentorService.isOutputPredictionQuestion(
                "Đoạn này bị lỗi gì? System.out.print(x); output.close();"));
        assertFalse(CodeMentorService.isOutputPredictionQuestion(null));
    }

    @Test
    void withoutAStrategyServiceTheAnswerIsNotTagged() {
        CodeMentorRequest request = new CodeMentorRequest();
        request.setStudentId("student-1");
        request.setCourseId("PRO192");
        request.setQuestion("Đoạn Java sau bị lỗi gì?");
        request.setCode("int x = \"10\";");
        StudentCourseMemory memory = new StudentCourseMemory();
        memory.setWeakTopics(new ArrayList<>());
        when(chatService.generate(any())).thenReturn("Biến int không thể nhận trực tiếp một String.");
        when(directiveService.resolveSupportLevel(any(), any(), any())).thenReturn("STANDARD");
        when(directiveService.buildTutorContext(any(), any(), any())).thenReturn("");
        lenient().when(memoryService.getOrCreateMemory("student-1", "PRO192")).thenReturn(memory);
        when(conversationService.saveExchangeWithMessages(
                eq("student-1"), any(), eq("PRO192"), any(), any(), any(), any(),
                eq("CODE"), any(), any(), any(), any(), any()))
                .thenReturn(new AiConversationService.SavedExchange("c-1", "u-1", "a-1"));

        CodeMentorResponse response = new CodeMentorService(
                chatService, memoryService, conversationService, answerCacheService, directiveService).mentor(request);

        assertNull(response.getTeachingStrategy());
    }

    @Test
    void followUpWithoutCodeUsesTheSessionHistoryAndSkipsTheSharedCache() {
        CodeMentorRequest request = new CodeMentorRequest();
        request.setStudentId("student-1");
        request.setCourseId("CSD201");
        request.setConversationId("conversation-1");
        request.setQuestion("Thế nếu đổi thứ tự hai dòng thì sao?");

        String history = """
                - Student: Code Mentor: void mystery(Node p) { if (p == null) return; mystery(p.next); System.out.print(p.info); }
                - Tutor: ## 1. Đoạn code làm gì ...""";
        when(conversationService.buildRecentCodeMentorContext("conversation-1", "student-1")).thenReturn(history);
        when(directiveService.resolveSupportLevel(any(), any(), any())).thenReturn("STANDARD");
        when(directiveService.buildTutorContext(any(), any(), any())).thenReturn("");
        StudentCourseMemory memory = new StudentCourseMemory();
        memory.setWeakTopics(new ArrayList<>());
        lenient().when(memoryService.getOrCreateMemory("student-1", "CSD201")).thenReturn(memory);
        when(chatService.generate(any())).thenReturn("## 1. Chẩn đoán vấn đề\nIn trước rồi mới gọi đệ quy.");
        when(conversationService.saveExchangeWithMessages(
                eq("student-1"), eq("conversation-1"), eq("CSD201"), any(), any(), any(), any(),
                eq("CODE"), any(), any(), any(), any(), any()))
                .thenReturn(new AiConversationService.SavedExchange("conversation-1", "u-2", "a-2"));

        CodeMentorResponse response = new CodeMentorService(
                chatService, memoryService, conversationService, answerCacheService, directiveService).mentor(request);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(chatService).generate(prompt.capture());
        assertTrue(prompt.getValue().contains("RECENT SESSION HISTORY"));
        assertTrue(prompt.getValue().contains("mystery(p.next)"), "the earlier code reaches the model");
        assertFalse(response.getAnswer().contains("chưa đủ thông tin"), "a code-less follow-up is not refused");
        verify(answerCacheService, never()).lookupCodeAnswer(any(), any(), any(), any());
    }

    @Test
    void answersStillTeachWithAWorkedExampleAndPracticeExercises() {
        String trace = CodeMentorService.learningFirstBlock(null, true);
        assertTrue(trace.contains("## 4. Ví dụ tương tự (giải mẫu)"));
        assertTrue(trace.contains("## 5. Bài tập tự luyện"));
        assertTrue(trace.contains("MAY fully work through a DIFFERENT, analogous example"));

        String debug = CodeMentorService.learningFirstBlock(null, false);
        assertTrue(debug.contains("## 6. Bài tập tự luyện"));
        assertTrue(CodeMentorService.sessionHistoryBlock("").isEmpty());
    }
}
