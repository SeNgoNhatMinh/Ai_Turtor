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
}
