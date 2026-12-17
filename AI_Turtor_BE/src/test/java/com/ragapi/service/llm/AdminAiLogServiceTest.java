package com.ragapi.service.llm;

import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.repository.AiConversationRepository;
import com.ragapi.repository.AiMessageRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAiLogServiceTest {
    @Test
    void naturalNumberedLessonWithoutQuizIsIncomplete() {
        AiConversationRepository conversations = mock(AiConversationRepository.class);
        AiMessageRepository messages = mock(AiMessageRepository.class);
        UserRepository users = mock(UserRepository.class);
        LocalDateTime now = LocalDateTime.now();
        when(users.findAll()).thenReturn(List.of());
        when(conversations.findAll()).thenReturn(List.of(AiConversation.builder()
                .id("c1").userId("student").courseId("course").build()));
        when(messages.findAll()).thenReturn(List.of(
                AiMessage.builder().conversationId("c1").role("STUDENT")
                        .content("Tôi muốn tìm hiểu về Bài 6: Dùng Expression Language trong JSP.")
                        .createdAt(now).build(),
                AiMessage.builder().conversationId("c1").role("ASSISTANT")
                        .content("Expression Language giúp truy cập dữ liệu trong JSP. "
                                + "Đây là phần giải thích khái niệm và ví dụ có nội dung đầy đủ.")
                        .createdAt(now.plusSeconds(1)).build()));

        assertThat(new AdminAiLogService(conversations, messages, users)
                .list(null, "course", null, null, null).get(0).get("status"))
                .isEqualTo("INCOMPLETE");
    }

    @Test
    void completedReviewMentioningTheLessonDoesNotRequireANewQuiz() {
        AiConversationRepository conversations = mock(AiConversationRepository.class);
        AiMessageRepository messages = mock(AiMessageRepository.class);
        UserRepository users = mock(UserRepository.class);
        LocalDateTime now = LocalDateTime.now();
        when(users.findAll()).thenReturn(List.of());
        when(conversations.findAll()).thenReturn(List.of(AiConversation.builder()
                .id("c2").userId("student").courseId("course").build()));
        when(messages.findAll()).thenReturn(List.of(
                AiMessage.builder().conversationId("c2").role("STUDENT")
                        .content("Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Bài 6: Expression Language")
                        .createdAt(now).build(),
                AiMessage.builder().conversationId("c2").role("ASSISTANT")
                        .content("Em đã làm đúng tất cả câu hỏi và bài tập. Hãy học bài tiếp theo.")
                        .createdAt(now.plusSeconds(1)).build()));

        assertThat(new AdminAiLogService(conversations, messages, users)
                .list(null, "course", null, null, null).get(0).get("status"))
                .isEqualTo("COMPLETED");
    }
}
