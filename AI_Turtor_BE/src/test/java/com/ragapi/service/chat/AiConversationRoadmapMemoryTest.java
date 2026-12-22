package com.ragapi.service.chat;

import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.repository.AiConversationRepository;
import com.ragapi.repository.AiMessageRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiConversationRoadmapMemoryTest {
    @Mock AiConversationRepository conversationRepository;
    @Mock AiMessageRepository messageRepository;
    @InjectMocks AiConversationService service;

    @Test
    void resolvesTheMostRecentRoadmapFromTheOwnedConversationBeyondPromptWindow() {
        when(conversationRepository.findByIdAndUserId("conversation", "student"))
                .thenReturn(Optional.of(AiConversation.builder()
                        .id("conversation").userId("student").courseId("PRJ301").build()));
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc("conversation")).thenReturn(List.of(
                AiMessage.builder().role("ASSISTANT").content("1. Bài 1: Java Enterprise\n2. Bài 2: Web Containers\n5. Bài 5: Sessions").build(),
                AiMessage.builder().role("STUDENT").content("Kiến trúc").build(),
                AiMessage.builder().role("ASSISTANT").content("1. Bài 1: Controllers\n2. Bài 2: Services\n5. Bài 5: Spring MVC").build()
        ));
        assertThat(service.latestRoadmapLessonTitle("conversation", "student", "PRJ301", 5))
                .isEqualTo("Bắt đầu bài 5: Spring MVC");
        assertThat(service.latestRoadmapLessonTitle("conversation", "student", "OTHER", 5)).isNull();
    }

    @Test
    void reviewUsesTheOriginalLessonInsteadOfTheShortChatHistory() {
        when(conversationRepository.findByIdAndUserId("conversation", "student"))
                .thenReturn(Optional.of(AiConversation.builder()
                        .id("conversation").userId("student").courseId("CEA201").build()));
        String lesson = "## 1. Khái niệm\n" + "Kiến trúc và tổ chức máy tính. ".repeat(80)
                + "\nRISC (Reduced Instruction Set Computer) là một xu hướng kiến trúc.\n"
                + "## Bài tập có hướng dẫn\n1. ____: IBM System/370\n2. ____: RISC\n"
                + "## Kiểm tra hiểu\nQ1. Câu hỏi không thuộc bài tập.";
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc("conversation"))
                .thenReturn(List.of(AiMessage.builder().role("ASSISTANT").content(lesson).build()));

        String evidence = service.latestLessonForPracticeReview("conversation", "student", "CEA201");

        assertThat(evidence).contains("RISC (Reduced Instruction Set Computer)", "2. ____: RISC")
                .doesNotContain("Q1. Câu hỏi không thuộc bài tập.");
        assertThat(service.latestLessonForPracticeReview("conversation", "student", "OTHER")).isBlank();
    }
}
