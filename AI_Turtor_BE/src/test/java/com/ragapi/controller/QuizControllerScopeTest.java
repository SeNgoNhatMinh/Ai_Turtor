package com.ragapi.controller;

import com.ragapi.dto.AiQueryResponse;
import com.ragapi.dto.LearnSuggestionRequest;
import com.ragapi.harness.gateway.CourseAnswerGateway;
import com.ragapi.harness.improve.ImproveSuggestionService;
import com.ragapi.harness.memory.StudentCourseMemoryService;
import com.ragapi.harness.quiz.QuizService;
import com.ragapi.harness.scope.CourseScopeGateService;
import com.ragapi.service.chat.AiConversationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class QuizControllerScopeTest {
    @Mock QuizService quizService;
    @Mock CourseAnswerGateway answerGateway;
    @Mock StudentCourseMemoryService memoryService;
    @Mock AiConversationService conversationService;
    @Mock ImproveSuggestionService suggestionService;
    @Mock CourseScopeGateService scopeGate;
    @InjectMocks QuizController controller;

    @Test
    void oldSuggestionForNewlyExcludedTopicCannotCreateAChatTurn() {
        LearnSuggestionRequest request = new LearnSuggestionRequest();
        request.setTopic("Excluded topic");
        when(scopeGate.assess("TEST101", "Excluded topic", ""))
                .thenReturn(new CourseScopeGateService.ScopeDecision(
                        CourseScopeGateService.Verdict.OUT_OF_SCOPE, null, "administrator policy"));

        var result = controller.learnFromSuggestion("student-1", "TEST101", request);

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        AiQueryResponse response = (AiQueryResponse) result.getBody();
        assertThat(response).isNotNull();
        assertThat(response.getMode()).isEqualTo("REFUSE");
        assertThat(response.getEscalated()).isFalse();
        assertThat(response.getSuggestionConsumed()).isFalse();
        verify(memoryService, never()).getOrCreateMemory(any(), any());
        verify(conversationService, never()).saveExchangeWithMessages(any(), any(), any(), any(), any(), any(), any());
    }
}
